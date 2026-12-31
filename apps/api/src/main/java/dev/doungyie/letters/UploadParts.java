package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import java.io.*;
import java.time.Clock;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@EnableScheduling
@Profile("mysql")
class UploadParts {
    static final int PART = 3*1024*1024;
    private record Key(long owner, UUID letter, long version, UUID upload, String type, int total) {}
    private record Buffer(long until, List<byte[]> chunks) {}
    private final Map<Key,Buffer> pending = new HashMap<>();
    private final Clock clock;
    private final PrivateData data;

    UploadParts(Clock clock, PrivateData data) {
        this.clock=clock;
        this.data=data;
    }

    @Scheduled(fixedDelay=30000)
    synchronized void expire() {
        pending.values().removeIf(buffer -> buffer.until()<=clock.millis());
    }

    InputStream accept(long owner,UUID letter,long version,UUID upload,String type,int index,int total,
                       InputStream stream) throws IOException {
        int max=switch(type) {
            case "image/jpeg","image/png" -> MediaFiles.MAX/2;
            case "audio/mpeg","audio/wav" -> MediaFiles.MAX;
            default -> throw ApiProblem.invalid();
        };
        if (total<=PART || total>max || index<0 || index>(total-1)/PART) throw ApiProblem.invalid();
        int length=Math.min(PART,total-index*PART);
        byte[] bytes=stream.readNBytes(length+1);
        if (bytes.length!=length) throw ApiProblem.invalid();
        var key=new Key(owner,letter,version,upload,type,total);
        String context="upload:"+owner+":"+letter+":"+upload+":";
        Buffer buffer;
        synchronized(this) {
            expire();
            if (index==0) {
                pending.keySet().removeIf(k->k.owner()==owner);
                if (pending.size()>=6) throw new ApiProblem(503,"UPLOAD_BUSY");
                pending.put(key,new Buffer(clock.millis()+180000,new ArrayList<>()));
            }
            buffer=pending.get(key);
            if (buffer==null || buffer.chunks().size()!=index) throw ApiProblem.conflict();
            if (index*PART+length<total) {
                buffer.chunks().add(data.sealBytes(bytes,context+index));
                return null;
            }
            pending.remove(key);
        }
        var streams=new ArrayList<InputStream>();
        for (int i=0;i<index;i++)
            streams.add(new ByteArrayInputStream(data.openBytes(buffer.chunks().get(i),context+i)));
        streams.add(new ByteArrayInputStream(bytes));
        return new SequenceInputStream(Collections.enumeration(streams));
    }
}

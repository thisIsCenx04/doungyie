package dev.doungyie.mail;

import java.net.http.*;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static dev.doungyie.mail.MailClient.Result.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GmailClientTest {
    @Test @SuppressWarnings({"unchecked","rawtypes"})
    void distinguishesRejectedAndAmbiguousDelivery() throws Exception {
        var http=mock(HttpClient.class);
        var token=mock(HttpResponse.class);
        when(token.statusCode()).thenReturn(200);
        when(token.body()).thenReturn("{\"access_token\":\"fixture\"}");
        var response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200,429,503);
        when(http.send(any(),any(HttpResponse.BodyHandler.class)))
            .thenReturn(token,response,token,response,token,response,token).thenThrow(new IOException());
        var client=new GmailClient(http,new ObjectMapper(),"a@example.test","id","secret","refresh");
        for (var expected : new MailClient.Result[]{SENT,RETRY,UNKNOWN,UNKNOWN})
            assertEquals(expected,client.send("fixture","b@example.test","Test","Test"));
        verify(http,times(4)).send(argThat(r->r.uri().getHost().equals("gmail.googleapis.com")
            && r.headers().firstValue("Authorization").orElse("").equals("Bearer fixture")),any());
    }
}

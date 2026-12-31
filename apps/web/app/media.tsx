'use client';

import { useEffect, useRef, useState } from 'react';
import type { Draft } from './letters/client';

export type Attachment = {id:string; mediaType:string; bytes:number};
type Editor = {draft:Draft; change:(next:Draft)=>void; run:(task:()=>Promise<void>)=>void};
const extensions:Record<string,string> = {'image/jpeg':'jpg','image/png':'png','audio/wav':'wav','audio/mpeg':'mp3'};

async function fetchFile(item:Attachment, letter?:string) {
  const result = await fetch('/api/media',{method:'POST',cache:'no-store',headers:{
    'X-Media-Action':letter?'owner':'guest','X-Letter':letter ?? '', 'X-File':item.id
  }});
  if (!result.ok) throw result.status;
  return URL.createObjectURL(await result.blob());
}

function Viewer({item,letter,index}:{item:Attachment;letter?:string;index:number}) {
  const [url,setUrl] = useState('');
  const [error,setError] = useState('');
  const [busy,setBusy] = useState(false);
  const alive = useRef(true);
  useEffect(()=>{
    alive.current=true;
    return ()=>{alive.current=false;};
  },[]);
  useEffect(()=>()=>{if(url) URL.revokeObjectURL(url);},[url]);
  const image = item.mediaType.startsWith('image/');
  const name = (image?'Ảnh ':'Ghi âm ') + index;
  async function load(download:boolean) {
    setBusy(true);
    setError('');
    try {
      const blob = await fetchFile(item,letter);
      if (!alive.current) { URL.revokeObjectURL(blob); return; }
      if (download) {
        const link = document.createElement('a');
        link.href=blob;
        link.download='doungyie-' + index + '.' + extensions[item.mediaType];
        link.click();
        setTimeout(()=>URL.revokeObjectURL(blob),1000);
      } else setUrl(blob);
    } catch {
      setUrl('');
      setError('Không thể mở tệp. Hãy kiểm tra kết nối và quyền đọc.');
    } finally { setBusy(false); }
  }
  return <>
    <strong>{name}</strong> · {Math.ceil(item.bytes/1024)} KB
    <div className="media-actions">
      <button type="button" className="back" disabled={busy} onClick={()=>url?setUrl(''):load(false)}>
        {url?'Ẩn tệp':image?'Xem ảnh':'Nghe ghi âm'}
      </button>
      <button type="button" className="back" disabled={busy} onClick={()=>load(true)}>Tải xuống</button>
    </div>
    {busy && <p role="status">Đang tải tệp…</p>}
    {error && <p role="alert">{error}</p>}
    {url && (image ? <img alt={name} src={url}/> : <audio aria-label={name} controls src={url}/>)}
  </>;
}

export function Media({items,letter,editor}:{items?:Attachment[];letter?:string;editor?:Editor}) {
  if (!items?.length && !editor) return null;
  function update(file?:File,id?:string) {
    if (!editor) return;
    const {draft,change,run} = editor;
    run(async()=>{
      const type = file?.type === 'audio/x-wav' ? 'audio/wav' : file?.type ?? '';
      if (file && !extensions[type]) throw 415;
      if (file && file.size > (type.startsWith('image/') ? 5 : 10)*1024*1024) throw 413;
      const part=3*1024*1024;
      const count=file?Math.ceil(file.size/part):1;
      if (!count) throw 400;
      const upload=crypto.randomUUID();
      for (let index=0;index<count;index++) {
        const headers=new Headers({
          'X-Media-Action':file?'add':'remove','Content-Type':type,'X-Letter':draft.id,
          'X-File':id ?? '', 'X-Version':String(draft.version)
        });
        if (file && count>1) {
          headers.set('X-Upload-Id',upload);
          headers.set('X-Upload-Index',String(index));
          headers.set('X-Upload-Total',String(file.size));
        }
        const body=file?.slice(index*part,(index+1)*part,type);
        const res=await fetch('/api/media',{method:'POST',cache:'no-store',body,headers});
        if (!res.ok) throw res.status;
        if (index===count-1 && res.status===200) change(await res.json());
        else if (index===count-1 || res.status!==202) throw 503;
      }
    });
  }
  return <section className="media" aria-label="Tệp đính kèm">
    {editor && <><label>Thêm ảnh hoặc ghi âm<input type="file" accept=".jpg,.jpeg,.png,.mp3,.wav"
      onChange={e=>{
        const file=e.currentTarget.files?.[0];
        e.currentTarget.value='';
        if (file) update(file);
      }}/></label>
      <p className="hint">Tối đa 5 ảnh JPG hoặc PNG, mỗi ảnh 5 MB và 1 bản MP3 hoặc WAV tối đa 10 MB.</p></>}
    {items?.map((item,i)=><div className="media-item" key={item.id}>
      <Viewer item={item} index={i+1} letter={letter}/>
      {editor && <button type="button" className="back" onClick={()=>update(undefined,item.id)}>Gỡ tệp</button>}
    </div>)}
  </section>;
}

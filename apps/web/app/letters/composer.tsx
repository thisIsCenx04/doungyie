import { Media } from '../media';
import { useState } from 'react';
import { api, Contact, Draft, localTime } from './client';

type Props = {
  discarded:()=>Promise<void>; draft?:Draft; contacts:Contact[]; add:(recipient:Contact)=>void;
  run:(task:()=>Promise<void>)=>void; done:(draft:Draft)=>void;
};
type Release = {mode:'DIRECT'|'SCHEDULED'; visibility:'PUBLIC'|'PRIVATE'; releaseAt?:string; timezone?:string};

export function Composer({draft,contacts,add,run,done,discarded}:Props) {
  const [saved,setSaved] = useState(draft);
  const [recipientId,select] = useState(draft?.recipientId ?? 0);
  const [label,setLabel] = useState(draft?.label ?? '');
  const [content,setContent] = useState(draft?.content ?? '');
  const [adding,setAdding] = useState(!contacts.length);
  const [step,setStep] = useState<'edit'|'preview'|'schedule'|'confirm'>('edit');
  const [otp,setOtp] = useState(false);
  const [deleting,setDeleting] = useState(false);
  const [code,setCode] = useState('');
  const [scheduled,schedule] = useState(false);
  const [plan,setPlan] = useState<Release>();
  const [notice,setNotice] = useState('');
  const [key] = useState(()=>crypto.randomUUID());
  const [publishKey] = useState(()=>crypto.randomUUID());
  const contact = contacts.find(c=>c.id===recipientId);
  const dirty = !saved || saved.label!==label || saved.content!==content || saved.recipientId!==recipientId;
  const browserZone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  const zone = browserZone === 'Asia/Saigon' ? 'Asia/Ho_Chi_Minh' : browserZone;
  async function save() {
    const data = {recipientId,label,content};
    const next = saved ? await api<Draft>('save',{data,id:saved.id,version:saved.version})
      : await api<Draft>('create',{data,key});
    setSaved(next);
    setNotice('Đã lưu nháp.');
  }
  if (step==='edit') return <>
    <h1>{saved ? 'Sửa bản nháp' : 'Viết thư'}</h1>
    {adding && <form method="post" onSubmit={e=>{
      e.preventDefault();
      const data = Object.fromEntries(new FormData(e.currentTarget));
      run(async()=>{
        const next = await api<Contact>('contact',{data});
        add(next);
        select(next.id);
        setAdding(false);
      });
    }}>
      <label>Tên gợi nhớ<input name="alias" required maxLength={100}/></label>
      <label>Email người nhận<input name="email" type="email" required maxLength={254}/></label>
      <button>Thêm người nhận</button>
      {contacts.length>0 && <button type="button" className="back" onClick={()=>setAdding(false)}>Hủy thêm</button>}
    </form>}
    {!adding && <form method="post" onChange={()=>setNotice('')} onSubmit={e=>{
      e.preventDefault();
      run(save);
    }}>
      <label>Người nhận<select required value={recipientId || ''} onChange={e=>select(Number(e.target.value))}>
        <option value="">Chọn người nhận</option>
        {contacts.map(c=><option key={c.id} value={c.id}>{c.alias} · {c.email}</option>)}
      </select></label>
      <button type="button" className="back" onClick={()=>setAdding(true)}>Thêm người nhận</button>
      <label>Nhãn thư<input required maxLength={120} value={label} onChange={e=>setLabel(e.target.value)}/></label>
      <p className="hint">Nếu cho phép tra cứu, khách có thể thấy nhãn này. Đừng ghi địa chỉ hoặc nội dung riêng tư vào nhãn.</p>
      <label>Nội dung<textarea value={content} rows={8} maxLength={20000} onChange={e=>setContent(e.target.value)}/></label>
      <div className="actions">
        <button disabled={!dirty || !contact || !label.trim()}>Lưu nháp</button>
        <button type="button" className="back" disabled={dirty || !content.trim()} onClick={()=>setStep('preview')}>Xem trước</button>
      </div>
      <div role="status">{notice}</div>
    </form>}
    {!adding && (saved && !dirty
      ? <Media items={saved.attachments} letter={saved.id} editor={{draft:saved,run,change:next=>{
          setSaved(next);
          setNotice('Đã cập nhật tệp.');
        }}}/>
      : <p className="hint">Lưu nháp để thêm ảnh hoặc ghi âm.</p>)}
    {saved && !adding && (deleting ? <>
      <p>Xóa bản nháp và tất cả tệp đính kèm? Bạn không thể hoàn tác.</p>
      <button onClick={()=>run(async()=>{
        await api('discard',{id:saved.id,version:saved.version});
        await discarded();
      })}>Xác nhận xóa nháp</button>
      <button className="back" onClick={()=>setDeleting(false)}>Giữ nháp</button>
    </> : <button className="back" onClick={()=>setDeleting(true)}>Xóa nháp</button>)}
  </>;
  if (!saved || !contact) return null;
  return <>
    <h1>{step==='preview' ? 'Xem trước' : step==='schedule' ? 'Thời điểm mở thư' : 'Kiểm tra lần cuối'}</h1>
    <p>Gửi đến <strong>{contact.alias}</strong> · {contact.email}</p>
    <section className="paper"><h2>{label}</h2><article>{content}</article><Media items={saved.attachments} letter={saved.id}/></section>
    {step==='preview' && <form method="post" autoComplete="off" onSubmit={e=>{
      e.preventDefault();
      const fields = new FormData(e.currentTarget);
      run(async()=>{
        const result = await api<{code:string;version:number}>('access',{id:saved.id,version:saved.version,
          data:{method:otp?'OTP':'CODE',question:fields.get('question'),answers:[fields.get('answer')],
            ignoreCase:false,ignoreAccents:false}});
        setSaved({...saved,version:result.version});
        setCode(result.code ?? '');
        setStep('schedule');
      });
    }}>
      <h2>Ai có thể mở?</h2>
      <label className="choice"><input type="radio" name="proof" checked={!otp} onChange={()=>setOtp(false)}/>Mã riêng do bạn trao</label>
      <label className="choice"><input type="radio" name="proof" checked={otp} onChange={()=>setOtp(true)}/>Mã OTP qua email</label>
      <p>Người nhận cần cả mã và câu trả lời đúng, kể cả dấu và chữ hoa.</p>
      <label>Câu hỏi kỷ niệm<input name="question" required maxLength={300}/></label>
      <label>Câu trả lời<input type="password" name="answer" required maxLength={150} autoComplete="off"/></label>
      <button>{otp?'Dùng OTP':'Tạo mã riêng'}</button>
      <button type="button" className="back" onClick={()=>setStep('edit')}>Sửa nháp</button>
    </form>}
    {step==='schedule' && <form method="post" onSubmit={e=>{
      e.preventDefault();
      const fields = new FormData(e.currentTarget);
      const visibility = fields.has('public') ? 'PUBLIC' : 'PRIVATE';
      if (scheduled) {
        const local = String(fields.get('at'));
        const date = new Date(local);
        const adjusted = new Date(date.getTime()-date.getTimezoneOffset()*60000);
        if (!Number.isFinite(date.getTime()) || date.getTime()<=Date.now() || adjusted.toISOString().slice(0,16)!==local) {
          setNotice('Chọn thời điểm hợp lệ trong tương lai.');
          return;
        }
        setPlan({mode:'SCHEDULED',visibility,releaseAt:date.toISOString(),timezone:zone});
      } else setPlan({mode:'DIRECT',visibility});
      setNotice('');
      setStep('confirm');
    }}>
      {otp ? <><h2>Xác thực qua email</h2><p>Khi mở thư, người nhận cần lấy mã tại {contact.email}. Chỉ dùng cách này khi dịch vụ email đã hoạt động.</p></> : <>
      <h2>Mã riêng</h2>
      <p>Hãy lưu mã trước khi tiếp tục. Mã chỉ hiện ở bước này. Gửi mã qua kênh khác với liên kết thư.</p>
      <code>{code}</code>
      <label className="choice"><input type="checkbox" required/>Tôi đã lưu mã riêng</label></>}
      <label className="choice"><input type="checkbox" name="public"/>Hiện nhãn khi khách tra cứu hồ sơ</label>
      <p className="hint">Mặc định chỉ có thể tìm thư qua liên kết riêng. Tra cứu còn cần bật trong hồ sơ.</p>
      <label className="choice"><input type="radio" name="mode" checked={!scheduled} onChange={()=>schedule(false)}/>Cho phép mở ngay</label>
      <label className="choice"><input type="radio" name="mode" checked={scheduled} onChange={()=>schedule(true)}/>Hẹn giờ</label>
      {scheduled && <><label>Ngày và giờ mở<input type="datetime-local" name="at" required/></label><p>{zone}</p></>}
      <button>Kiểm tra lịch gửi</button>
      {notice && <p role="alert">{notice}</p>}
    </form>}
    {step==='confirm' && plan && <>
      <p>{plan.visibility==='PRIVATE' ? 'Chỉ tìm được qua liên kết riêng.' : 'Khách tra cứu có thể thấy nhãn khi hồ sơ được bật.'}</p>
      {plan.releaseAt ? <p>Có thể mở từ <strong>{localTime(plan.releaseAt)}</strong> · <span>{plan.timezone}</span></p>
        : <p>Người nhận có thể xác thực ngay sau khi bạn xác nhận.</p>}
      <p>Sau khi xác nhận, bạn chỉ có thể thu hồi thư. Kiểm tra kỹ địa chỉ và sự đồng ý của người nhận trước khi gửi.</p>
      <button onClick={()=>run(async()=>{
        const result = await api<{state:string}>('publish',{key:publishKey,id:saved.id,version:saved.version,data:plan});
        setCode('');
        done({...saved,state:result.state,releaseAt:plan.releaseAt,timezone:plan.timezone});
      })}>{scheduled ? 'Xác nhận hẹn giờ' : 'Xác nhận mở ngay'}</button>
      <button className="back" onClick={()=>setStep('schedule')}>Chọn lại thời điểm</button>
    </>}
  </>;
}

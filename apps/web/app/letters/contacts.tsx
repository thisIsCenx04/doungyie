import { useState } from 'react';
import { api, Contact } from './client';

export function Contacts({items,run,changed}:{
  items:Contact[]; run:(task:()=>Promise<void>)=>void; changed:(msg:string)=>Promise<void>
}) {
  const [edit,setEdit] = useState<Contact>();
  const [confirm,setConfirm] = useState(false);
  function choose(contact?:Contact) {
    setEdit(contact);
    setConfirm(false);
  }
  function save(remove:boolean, data?:{alias:string;email?:string}) {
    run(async()=>{
      try {
        await api(remove?'removeContact':edit?'editContact':'contact',{id:edit?.id,data});
      } catch (status) { throw status===409?'linked':status; }
      choose();
      await changed(remove?'Đã xóa liên hệ.':'Đã lưu liên hệ.');
    });
  }
  return <>
    <h1>Danh bạ</h1>
    {!edit && (!items.length ? <p>Chưa có người nhận.</p> :
      <ul>{items.map(item=><li key={item.id}>
        <button onClick={()=>choose(item)} aria-label={item.alias}><strong>{item.alias}</strong><span>{item.email}</span></button>
      </li>)}</ul>)}
    <h2>{edit?'Sửa liên hệ':'Người nhận mới'}</h2>
    <form key={edit?.id ?? items.length+'new'} method="post" onSubmit={event=>{
      event.preventDefault();
      const fields = new FormData(event.currentTarget);
      const email = String(fields.get('email')).trim();
      save(false,{alias:String(fields.get('alias')).trim(),email:email===edit?.email?undefined:email});
    }}>
      <label>Tên gợi nhớ<input required name="alias" maxLength={100} defaultValue={edit?.alias}/></label>
      <label>Email người nhận<input required name="email" type="email" maxLength={254} defaultValue={edit?.email}/></label>
      <button>{edit?'Lưu thay đổi':'Thêm người nhận'}</button>
      {edit && <button className="back" type="button" onClick={()=>choose()}>Hủy sửa</button>}
    </form>
    {edit && (confirm ? <>
      <p>Xóa {edit.alias} khỏi danh bạ?</p>
      <button onClick={()=>save(true)}>Xác nhận xóa</button>
      <button className="back" onClick={()=>setConfirm(false)}>Giữ liên hệ</button>
    </> : <button className="back" onClick={()=>setConfirm(true)}>Xóa liên hệ</button>)}
  </>;
}

'use client';

import { Privacy } from './privacy';
import { Support, type Report } from './support';
import { Media } from '../media';
import { useEffect, useRef, useState } from 'react';
import { Account } from './account';
import { Contacts } from './contacts';
import { Composer } from './composer';
import { api, Contact, Draft, Entry, labels, list, localTime, message, Profile, Summary } from './client';
import './sender.css';

type View = 'checking'|'login'|'closing'|'letters'|'compose'|'detail'|'history'|'profile'|'contacts'|'support';

export default function Sender() {
  const [view,show] = useState<View>('checking');
  const [reports,setReports] = useState<Report[]>([]);
  const [letters,setLetters] = useState<Summary[]>([]);
  const [contacts,setContacts] = useState<Contact[]>([]);
  const [draft,select] = useState<Draft>();
  const [profile,setProfile] = useState<Profile>();
  const [history,setHistory] = useState<Entry[]>([]);
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  const [confirm,setConfirm] = useState(false);
  const [revokeKey,setRevokeKey] = useState('');
  const [notice,setNotice] = useState('');
  const generation = useRef(0);
  const root = useRef<HTMLElement>(null);

  function clear() {
    generation.current++;
    show('login');
    setReports([]);
    setLetters([]);
    setContacts([]);
    select(undefined);
    setProfile(undefined);
    setHistory([]);
    setBusy(false);
    setNotice('');
    setError('');
  }

  async function run(task:()=>Promise<void>) {
    const current = generation.current;
    setBusy(true);
    setError('');
    setNotice('');
    try { await task(); }
    catch (status) {
      if (current !== generation.current) return;
      if (status===401) clear();
      setError(message(status));
    } finally {
      if (current===generation.current) setBusy(false);
    }
  }

  async function support() {
    setReports(await api<Report[]>('reports'));
    show('support');
  }

  async function inbox() {
    try { await loadOwner(); }
    catch (status) {
      if (status!==403) throw status;
      await support();
    }
  }

  async function loadOwner() {
    const [all,people,info] = await Promise.all([
      list<Summary>('letters'), list<Contact>('recipients'), api<Profile>('profile')
    ]);
    setLetters(all);
    setContacts(people);
    setProfile(info);
    select(undefined);
    show('letters');
  }

  function detail(letter:Draft) {
    select(letter);
    setConfirm(false);
    setRevokeKey(crypto.randomUUID());
    show('detail');
  }

  async function logout() {
    clear();
    show('closing');
    setBusy(true);
    try {
      await api('logout');
      show('login');
    } catch (status) {
      if (status === 401) show('login');
      else setError('Không thể xác nhận đăng xuất. Hãy thử lại hoặc đóng trình duyệt nếu dùng máy chung.');
    } finally {
      setBusy(false);
    }
  }

  useEffect(()=>{
    let active = true;
    inbox().catch(status=>{
      if (active) {
        show('login');
        if (status!==401) setError(message(status));
      }
    });
    const leave = () => {
      document.body.hidden = true;
      clear();
    };
    const restore = (event:PageTransitionEvent) => {
      if (event.persisted) location.reload();
    };
    window.addEventListener('pagehide',leave);
    window.addEventListener('pageshow',restore);
    return ()=>{
      active=false;
      window.removeEventListener('pagehide',leave);
      window.removeEventListener('pageshow',restore);
    };
  },[]);

  useEffect(()=>{
    root.current?.focus();
  },[view]);

  const signedIn = view!=='login' && view!=='checking' && view!=='closing';
  const contact = contacts.find(c=>c.id===draft?.recipientId);

  return <main className="sender" ref={root} tabIndex={-1}>
    <header><a href="/">DoungYie</a>
      {signedIn && <button className="back" disabled={busy} onClick={logout}>Đăng xuất</button>}
    </header>
    <fieldset disabled={busy}>
      {view==='support' && <Support reports={reports} refresh={support} run={run}/>}
      {signedIn && view!=='support' && <nav aria-label="Người gửi">
        <button className="back" onClick={()=>run(inbox)}>Thư của tôi</button>
        <button className="back" onClick={()=>run(async()=>{
          setContacts(await list<Contact>('recipients'));
          show('contacts');
        })}>Danh bạ</button>
        <button className="back" onClick={()=>run(async()=>{
          setHistory(await api<Entry[]>('activity'));
          show('history');
        })}>Lịch sử</button>
        <button className="back" onClick={()=>{show('profile');setError('');setNotice('');}}>Hồ sơ</button>
      </nav>}
      {view==='login' && <Account run={run} signedIn={inbox} clear={()=>setError('')}/>}
      {view==='closing' && !busy && <button onClick={logout}>Thử đăng xuất lại</button>}
      {view==='letters' && <>
        <h1>Thư của tôi</h1>
        {!letters.length && <p>Bạn chưa có thư. Hãy bắt đầu bằng một bản nháp chỉ mình bạn thấy.</p>}
        <button onClick={()=>{select(undefined);show('compose');}}>Viết thư</button>
        <ul>{letters.map(letter=><li key={letter.id}>
          <button onClick={()=>run(async()=>{
            const full = await api<Draft>('read',{id:letter.id});
            if (full.state==='DRAFT') {select(full);show('compose');}
            else detail(full);
          })}><strong>{letter.label}</strong><span>{letter.firstOpenedAt && letter.state==='RELEASED' ? 'Đã đọc' : labels[letter.state]}</span></button>
        </li>)}</ul>
      </>}
      {view==='contacts' && <Contacts items={contacts} run={run} changed={async msg=>{
        setContacts(await list<Contact>('recipients'));
        setNotice(msg);
      }}/>}
      {view==='compose' && <Composer draft={draft} contacts={contacts} add={c=>setContacts(old=>[...old,c])}
        run={run} done={detail} discarded={async()=>{await inbox();setNotice('Đã xóa nháp.');}}/>}
      {view==='detail' && draft && <>
        <h1>{draft.label}</h1>
        <p><strong>{labels[draft.state]}</strong> · {contact?.alias} · …{draft.id.slice(-8)}</p>
        {draft.releaseAt && draft.timezone && draft.state==='ARMED' &&
          <p>Hẹn mở lúc <time dateTime={draft.releaseAt}>{localTime(draft.releaseAt,draft.timezone)}</time><span>{draft.timezone}</span></p>}
        {draft.firstOpenedAt && <p>Mở lần đầu vào {localTime(draft.firstOpenedAt)}</p>}
        <article>{draft.content}</article>
        <Media items={draft.attachments} letter={draft.id}/>
        {draft.state!=='REVOKED' && <>
          {draft.state==='PAUSED' ? <p>Hỗ trợ đã tạm dừng thư. Người nhận không thể mở thư lúc này.</p> : <>
          <label>Liên kết dành cho người nhận<input readOnly onFocus={e=>e.target.select()}
            value={location.origin + '/#letter=' + draft.id}/></label>
          <p>Nếu dùng mã riêng, hãy gửi mã qua một kênh khác. Người nhận chỉ có thể xác thực khi thư được phép mở.</p>
          <details>
            <summary>Gửi báo cáo cho hỗ trợ</summary>
            <p>Báo cáo không tự dừng gửi thư. Nếu cần dừng ngay, hãy thu hồi thư.</p>
            <button className="back" onClick={()=>run(async()=>{
              await api('report',{id:draft.id});
              setNotice('Đã gửi báo cáo cho bộ phận hỗ trợ.');
            })}>Yêu cầu kiểm tra</button>
          </details>
          </>}
          {!confirm ? <button onClick={()=>setConfirm(true)}>Thu hồi</button> : <>
            <p>Thu hồi sẽ dừng lịch và đóng các phiên đọc. Bạn không thể lấy lại bản người nhận đã lưu.</p>
            <button onClick={()=>run(async()=>{
              await api('revoke',{id:draft.id,version:draft.version,key:revokeKey});
              detail({...draft,state:'REVOKED'});
            })}>Xác nhận thu hồi</button>
            <button className="back" onClick={()=>setConfirm(false)}>Giữ thư</button>
          </>}
        </>}
      </>}
      {view==='history' && <>
        <h1>Lịch sử</h1>
        <p>{history.length ? 'Tối đa 100 hoạt động gần đây. Mỗi thư được nhận diện bằng tám ký tự cuối.' : 'Chưa có hoạt động nào.'}</p>
        <ul>{history.map((item,index)=><li className="event" key={index}>
          <strong>{item.event==='ARMED'?'Đã hẹn giờ':labels[item.event]}</strong> · …{item.reference}
          <time dateTime={item.occurredAt}>{localTime(item.occurredAt)}</time>
        </li>)}</ul>
      </>}
      {view==='profile' && profile && <>
        <h1>Hồ sơ</h1>
        <form method="post" onSubmit={event=>{
          event.preventDefault();
          const fields = new FormData(event.currentTarget);
          run(async()=>{
            setProfile(await api<Profile>('settings',{data:{
              displayName:fields.get('displayName'), lookupOptIn:fields.has('lookup')
            }}));
            setNotice('Đã lưu hồ sơ.');
          });
        }}>
          <label>Tên hiển thị<input name="displayName" defaultValue={profile.displayName ?? ''} required maxLength={120}/></label>
          <label className="choice"><input type="checkbox" name="lookup" defaultChecked={profile.lookupOptIn}/>
            Cho phép người có mã hồ sơ xem tên và nhãn thư công khai</label>
          <button>Lưu hồ sơ</button>
        </form>
        {profile.publicCode && profile.lookupOptIn && <label>Liên kết hồ sơ<input readOnly onFocus={e=>e.target.select()}
          value={location.origin + '/#profile=' + profile.publicCode}/></label>}
        <Privacy run={run} deleted={()=>{clear(); setNotice('Đã xóa tài khoản.');}}/>
      </>}
    </fieldset>
    <div role="status">{busy || view==='checking' ? 'Đang xử lý…' : notice}</div>
    {error && <p role="alert">{error}</p>}
  </main>;
}

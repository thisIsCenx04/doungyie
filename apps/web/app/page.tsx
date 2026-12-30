'use client';

import { Media, type Attachment } from './media';
import { FormEvent, useEffect, useRef, useState } from 'react';

type Label = {ref: string; label: string};
type Directory = {displayName: string; letters: Label[]};
type Letter = {attachments:Attachment[]; label: string; content: string};
type Action = 'lookup' | 'start' | 'verify' | 'answer' | 'read' | 'close' | 'report';
type Screen = 'lookup' | 'list' | 'verify' | 'answer' | 'read' | 'closing';

async function request(action: Action, value = '', id = '') {
  const result = await fetch('/api/guest', {
    method: 'POST', headers: {'Content-Type':'application/json'}, cache: 'no-store',
    body: JSON.stringify({action, value, id}), keepalive: action === 'close'
  });
  if (!result.ok) throw result.status;
  return result.json();
}

function message(status: unknown) {
  if (!navigator.onLine) return 'Bạn đang ngoại tuyến. Hãy kết nối mạng rồi thử lại.';
  if (status === 429) return 'Bạn đã thử nhiều lần. Vui lòng đợi một lúc rồi thử lại.';
  if (status === 401) return 'Phiên đọc đã kết thúc. Hãy xác thực lại để đọc thư.';
  if (status === 404) return 'Chưa thể mở lời nhắn. Hãy kiểm tra mã hoặc liên hệ người gửi.';
  if (status === 400) return 'Thông tin chưa khớp hoặc mã đã hết hạn. Hãy kiểm tra và thử lại.';
  return 'Chưa kết nối được với DoungYie. Vui lòng thử lại sau.';
}

export default function Home() {
  const [screen, setScreen] = useState<Screen>('lookup');
  const [directory, setDirectory] = useState<Directory>();
  const [letter, setLetter] = useState<Letter>();
  const [question, setQuestion] = useState('');
  const [challenge, setChallenge] = useState('');
  const [target, setTarget] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const title = useRef<HTMLHeadingElement>(null);
  const sequence = useRef(0);
  const reading = useRef(false);
  const [ready, setReady] = useState(false);

  function clear() {
    sequence.current++;
    setLetter(undefined);
    setScreen('lookup');
    setDirectory(undefined);
    setChallenge('');
    setTarget('');
    setQuestion('');
    setError('');
    setNotice('');
    setBusy(false);
  }

  async function submit(action: Action, value = '') {
    const current = ++sequence.current;
    setBusy(true);
    setError('');
    setNotice('');
    try {
      const data = await request(action, value, challenge);
      if (current !== sequence.current) return;
      if (action === 'report') {
        setNotice('Đã gửi báo cáo cho bộ phận hỗ trợ.');
      } else if (action === 'lookup') {
        setDirectory(data);
        setScreen('list');
      } else if (action === 'start') {
        setTarget(value);
        setChallenge(data.id);
        setScreen('verify');
      } else if (action === 'verify') {
        setQuestion(data.question);
        setScreen('answer');
      } else if (action === 'answer') {
        reading.current = true;
        const opened = await request('read');
        if (current !== sequence.current) return;
        history.pushState({reading: true}, '', '/');
        setLetter(opened);
        setQuestion('');
        setChallenge('');
        setScreen('read');
      }
    } catch (status) {
      if (current === sequence.current) {
        if (reading.current && (action !== 'report' || status === 401)) {
          reading.current = false;
          void request('close').catch(() => {});
          clear();
        }
        setError(message(status));
      }
    } finally {
      if (current === sequence.current) setBusy(false);
    }
  }

  async function close() {
    sequence.current++;
    reading.current = false;
    setLetter(undefined);
    setScreen('closing');
    setError('');
    try {
      await request('close');
      clear();
      setNotice('Bạn đã đóng thư và kết thúc phiên đọc.');
    } catch {
      setError('Chưa xác nhận được việc đóng phiên. Hãy thử lại hoặc đóng trình duyệt nếu dùng máy chung.');
    }
  }

  useEffect(() => {
    setReady(true);
    const followLink = () => {
      const link = new URLSearchParams(window.location.hash.slice(1));
      const ref = link.get('letter');
      const code = link.get('profile');
      if (!ref && !code) return;
      history.replaceState(null, '', '/');
      if (reading.current) {
        void close();
        return;
      }
      clear();
      void submit(ref ? 'start' : 'lookup', ref || code || '');
    };
    followLink();
    const leave = () => {
      if (reading.current) void request('close').catch(() => {});
      reading.current = false;
      clear();
      document.body.hidden = true;
    };
    const restore = (event: PageTransitionEvent) => {
      if (event.persisted) location.reload();
    };
    const back = () => {
      if (reading.current) void close();
    };
    window.addEventListener('popstate', back);
    window.addEventListener('hashchange', followLink);
    window.addEventListener('pagehide', leave);
    window.addEventListener('pageshow', restore);
    return () => {
      window.removeEventListener('popstate', back);
      window.removeEventListener('hashchange', followLink);
      window.removeEventListener('pagehide', leave);
      window.removeEventListener('pageshow', restore);
    };
  }, []);

  useEffect(() => {
    if (sequence.current) title.current?.focus();
    if (screen !== 'read') return;
    const deadline = Date.now() + 15 * 60 * 1000;
    const check = () => {
      if (Date.now() >= deadline && reading.current) void close();
    };
    const timer = window.setTimeout(check, 15 * 60 * 1000);
    document.addEventListener('visibilitychange', check);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('visibilitychange', check);
    };
  }, [screen]);

  function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!ready || busy || screen === 'list' || screen === 'read' || screen === 'closing') return;
    const value = String(new FormData(event.currentTarget).get('value') ?? '').trim();
    if (screen !== 'lookup') event.currentTarget.reset();
    void submit(screen, value);
  }

  const heading = {
    lookup: 'Tìm thư của bạn', list: 'Thư từ ' + directory?.displayName,
    verify: 'Xác thực để mở thư', answer: 'Một câu hỏi kỷ niệm', read: letter?.label, closing: 'Thư đã được ẩn'
  }[screen];
  return <main>
    <header>DoungYie <a href="/letters" className="sender-link">Gửi thư</a></header>
    <h1 ref={title} tabIndex={-1}>{heading}</h1>
    {screen === 'lookup' && <p>Nhập mã hồ sơ người gửi đã chia sẻ với bạn. Bạn có thể đọc thư ngay tại đây mà không cần tài khoản.</p>}
    {screen === 'list' && directory && <>
      <p>{directory.letters.length ? 'Chọn lời nhắn dành cho bạn. Mỗi thư cần xác thực riêng.' : 'Hiện chưa có thư nào hiển thị.'}</p>
      <ul>{directory.letters.map(item => <li key={item.ref}>
        <button type="button" disabled={busy} onClick={() => submit('start', item.ref)}>
          <strong>{item.label}</strong><span>Đã khóa</span>
        </button>
      </li>)}</ul>
    </>}
    {screen === 'verify' && <p>Nhập mã riêng người gửi đã trao cho bạn hoặc mã trong email. Mã email có hiệu lực 5 phút.</p>}
    {screen === 'answer' && <p>Câu trả lời chỉ dùng để xác thực quyền đọc lá thư này.</p>}
    {(screen === 'lookup' || screen === 'verify' || screen === 'answer') &&
      <form method="post" key={screen + challenge} onSubmit={send} autoComplete="off">
        <label htmlFor="value">{screen === 'lookup' ? 'Mã hồ sơ' : screen === 'verify' ? 'Mã xác thực' : question}</label>
        <input id="value" name="value" required type={screen === 'lookup' ? 'text' : 'password'}
          autoComplete={screen === 'verify' ? 'one-time-code' : 'off'} spellCheck={false}
          maxLength={screen === 'answer' ? 150 : 64} disabled={!ready} readOnly={busy}/>
        <button disabled={!ready || busy}>{screen === 'lookup' ? 'Tìm thư' : screen === 'verify' ? 'Xác thực' : 'Mở thư'}</button>
      </form>}
    {screen === 'read' && letter && <>
      <article>{letter.content}</article>
      <Media items={letter.attachments}/>
      <button type="button" onClick={close}>Đóng thư</button>
      <p className="hint">Hãy đóng thư trước khi rời máy dùng chung.</p>
      <details>
        <summary>Thư này không dành cho bạn?</summary>
        <p>Bạn có thể báo nhầm người nhận. Bộ phận hỗ trợ chỉ nhận mã báo cáo và thời điểm gửi.</p>
        <button className="back" disabled={busy} onClick={()=>submit('report')}>Báo nhầm người nhận</button>
      </details>
    </>}
    <div role="status">{busy ? 'Đang xử lý…' : notice}</div>
    {error && <p role="alert">{error}</p>}
    {(screen === 'verify' || screen === 'answer') && error &&
      <button className="back" type="button" disabled={busy} onClick={() => submit('start', target)}>Xác thực lại từ đầu</button>}
    {screen === 'closing' && error && <button onClick={close}>Thử đóng lại</button>}
    {screen !== 'closing' && screen !== 'read' && screen !== 'lookup' &&
      <button className="back" type="button" disabled={busy} onClick={clear}>Tra cứu lại</button>}
  </main>;
}

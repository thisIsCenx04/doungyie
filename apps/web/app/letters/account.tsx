import { useState } from 'react';
import { api } from './client';

const steps = {
  login:'Đăng nhập', register:'Đăng ký', verify:'Xác minh email',
  forgot:'Quên mật khẩu', reset:'Đặt lại mật khẩu'
};

export function Account({run, signedIn, clear}:{
  run:(task:()=>Promise<void>)=>void; signedIn:()=>Promise<void>; clear:()=>void
}) {
  const [step,setStep] = useState<keyof typeof steps>('login');
  const [hint,setHint] = useState('');
  const proof = step === 'verify' || step === 'reset';
  function show(next:keyof typeof steps, text='') {
    clear();
    setStep(next);
    setHint(text);
  }
  return <>
    <h1>{steps[step]}</h1>
    <p>{hint || 'Đăng nhập để soạn thư, hẹn giờ và xem lại những thư bạn đã gửi.'}</p>
    <form key={step} method="post" onSubmit={event=>{
      event.preventDefault();
      const data = Object.fromEntries(new FormData(event.currentTarget));
      run(async()=>{
        await api(step,{data});
        if (step === 'login') await signedIn();
        else if (proof) show('login','Mật khẩu đã được thiết lập. Bạn có thể đăng nhập.');
        else show(step === 'register' ? 'verify' : 'reset',
          'Nếu địa chỉ hợp lệ, hãy nhập mã nhận được trong vòng 15 phút. Nếu chưa nhận được, hãy kiểm tra thư rác.');
      });
    }}>
      {proof ? <label>Mã xác nhận<input name="token" autoComplete="one-time-code" required minLength={43} maxLength={43}/></label>
        : <label>Email<input name="email" type="email" autoComplete="username" required maxLength={254}/></label>}
      {(step === 'login' || proof) && <label>{proof ? 'Mật khẩu mới (tối thiểu 12 ký tự)' : 'Mật khẩu'}
        <input type="password" name="password" minLength={12} maxLength={128} required
          autoComplete={proof ? 'new-password' : 'current-password'}/></label>}
      <button>{steps[step]}</button>
    </form>
    <div className="actions">{step === 'login' ? <>
      <button className="back" onClick={()=>show('register','Dùng email của bạn để tạo tài khoản gửi thư.')}>Tạo tài khoản</button>
      <button className="back" onClick={()=>show('forgot','Nhập địa chỉ email đã đăng ký.')}>Quên mật khẩu</button>
    </> : <button className="back" onClick={()=>show('login')}>Trở về đăng nhập</button>}</div>
  </>;
}

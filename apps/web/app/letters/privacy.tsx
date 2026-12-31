import { api } from './client';

export function Privacy({run,deleted}:{run:(task:()=>Promise<void>)=>void;deleted:()=>void}) {
  return <section>
    <h2>Dữ liệu cá nhân</h2>
    <details>
      <summary>Tải bản sao dữ liệu</summary>
      <p>Tệp ZIP chứa hồ sơ, danh bạ, lịch sử, phiên bản thư hiện tại và tệp đính kèm. Bản sao không được mã hóa. Chỉ tải trên thiết bị riêng.</p>
      <form method="post" onSubmit={e=>{
        e.preventDefault();
        const password=new FormData(e.currentTarget).get('password');
        e.currentTarget.reset();
        run(async()=>{
          const res=await fetch('/api/owner',{method:'POST',cache:'no-store',headers:{'Content-Type':'application/json'},
            body:JSON.stringify({action:'exportData',data:{password}})});
          if (!res.ok) throw res.status;
          const blob=await res.blob();
          const tail=await blob.slice(-512).text();
          if (!tail.includes('complete.json')) throw 503;
          const a=document.createElement('a');
          a.href=URL.createObjectURL(blob);
          a.download='doungyie.zip';
          a.click();
          setTimeout(()=>URL.revokeObjectURL(a.href),30000);
        });
      }}>
        <label>Mật khẩu để tải dữ liệu<input type="password" required name="password" autoComplete="current-password"/></label>
        <button>Tải tệp ZIP</button>
      </form>
    </details>
    <details>
      <summary>Xóa tài khoản</summary>
      <p>Thư, hồ sơ, lịch sử và danh bạ sẽ bị xóa. Phiên đọc sẽ đóng. Tệp trên kho lưu trữ được đưa vào hàng đợi xóa. Bản sao lưu và tệp người nhận đã tải có thể vẫn còn.</p>
      <form method="post" onSubmit={e=>{
        e.preventDefault();
        const fields=new FormData(e.currentTarget);
        e.currentTarget.reset();
        run(async()=>{
          await api('erase',{data:{password:fields.get('password'),confirm:fields.has('confirm')}});
          deleted();
        });
      }}>
        <label>Mật khẩu để xóa tài khoản<input type="password" required name="password" autoComplete="current-password"/></label>
        <label className="choice"><input required type="checkbox" name="confirm"/>Tôi hiểu thao tác này không thể hoàn tác.</label>
        <button>Xóa vĩnh viễn tài khoản</button>
      </form>
    </details>
  </section>;
}

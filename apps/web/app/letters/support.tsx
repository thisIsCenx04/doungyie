import { useState } from 'react';
import { api, localTime } from './client';

export type Report = {id:string;source:'READER'|'OWNER';reportedAt:string};

export function Support({reports,refresh,run}:{reports:Report[];refresh:()=>Promise<void>;run:(task:()=>Promise<void>)=>void}) {
  const [target,setTarget] = useState('');
  return <>
    <h1>Báo cáo chờ xử lý</h1>
    <p>Chỉ hiển thị mã báo cáo, nguồn và thời điểm. Tối đa 100 báo cáo cũ nhất.</p>
    <button className="back" onClick={()=>run(refresh)}>Làm mới</button>
    {!reports.length && <p>Không có báo cáo đang chờ.</p>}
    {reports.map(report=><section className="paper" key={report.id}>
      <h2>{report.source==='OWNER'?'Người gửi yêu cầu kiểm tra':'Người đọc báo nhận nhầm'}</h2>
      <time dateTime={report.reportedAt}>{localTime(report.reportedAt)}</time>
      <code>{report.id}</code>
      {target===report.id ? <>
        <p>Tạm dừng sẽ chặn mở thư, đóng các phiên đọc và hủy thông báo đang chờ. Hỗ trợ không thể tự mở lại.</p>
        <button onClick={()=>run(async()=>{
          await api('pause',{id:report.id});
          setTarget('');
          await refresh();
        })}>Xác nhận tạm dừng</button>
        <button className="back" onClick={()=>setTarget('')}>Hủy</button>
      </> : <button className="back" onClick={()=>setTarget(report.id)}>Tạm dừng thư</button>}
    </section>)}
  </>;
}

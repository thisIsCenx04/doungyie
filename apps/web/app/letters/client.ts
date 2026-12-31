import type { Attachment } from '../media';
export type Contact = {id:number; alias:string; email:string};
export type Summary = {id:string; label:string; recipientId:number; version:number; state:string; firstOpenedAt?:string|null};
export type Draft = Summary & {attachments:Attachment[]; content:string; releaseAt?:string|null; timezone?:string|null};
export type Profile = {displayName:string|null; publicCode:string|null; lookupOptIn:boolean};
export type Entry = {reference:string; event:string; occurredAt:string};

type Args = {data?:unknown; id?:string|number; version?:number; key?:string; after?:string|number};
export async function api<T = void>(action:string, args:Args = {}):Promise<T> {
  const res = await fetch('/api/owner', {method:'POST', cache:'no-store',
    headers:{'Content-Type':'application/json'}, body:JSON.stringify({action,...args})});
  if (!res.ok) throw res.status;
  return res.json();
}

export async function list<T extends {id:number|string}>(name:'letters'|'recipients') {
  const all:T[] = [];
  for (;;) {
    const page = await api<T[]>(name,{after:all.at(-1)?.id});
    all.push(...page);
    if (page.length < 100) return all;
  }
}

export function message(status:unknown) {
  if (!navigator.onLine) return 'Bạn đang ngoại tuyến. Hãy kết nối lại rồi thử tiếp.';
  if (status === 400) return 'Hãy kiểm tra lại thông tin đã nhập và thời gian gửi.';
  if (status === 401) return 'Phiên đã hết hạn hoặc thông tin đăng nhập chưa đúng. Hãy đăng nhập lại.';
  if (status === 403) return 'Không thể xác nhận yêu cầu. Hãy kiểm tra mật khẩu và quyền truy cập.';
  if (status === 404) return 'Không thể mở mục này. Hãy tải lại danh sách.';
  if (status === 'linked') return 'Liên hệ đang gắn với thư. Bạn chỉ có thể đổi tên gợi nhớ.';
  if (status === 409) return 'Thư đã thay đổi. Hãy giữ lại phần bạn vừa viết rồi mở lại bản mới nhất trước khi sửa.';
  if (status === 413) return 'Tệp quá lớn. Hãy chọn ảnh tối đa 5 MB hoặc ghi âm tối đa 10 MB.';
  if (status === 415) return 'Hãy chọn ảnh JPG, PNG hoặc bản ghi MP3, WAV.';
  if (status === 503) return 'Dịch vụ tạm thời gián đoạn. Hãy thử lại sau.';
  if (status === 429) return 'Bạn đã thử nhiều lần. Hãy đợi một lúc rồi thử lại.';
  return 'Chưa thể kết nối. Vui lòng thử lại.';
}

export const labels:Record<string,string> = {
  CREATED:'Đã tạo nháp', UPDATED:'Đã cập nhật', DRAFT:'Bản nháp', ARMED:'Đã hẹn', PAUSED:'Đã tạm dừng',
  RELEASED:'Đã cho phép mở', REVOKED:'Đã thu hồi', OPENED:'Đã mở lần đầu', DELETED:'Đã xóa nháp'
};

export function localTime(instant:string, timeZone?:string) {
  return new Date(instant).toLocaleString('vi-VN',{dateStyle:'long', timeStyle:'short', timeZone});
}

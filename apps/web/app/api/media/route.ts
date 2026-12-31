import { NextRequest, NextResponse } from 'next/server';

const uuid = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i;
const formats = ['image/jpeg','image/png','audio/mpeg','audio/wav'];
const privateHeaders = {'Cache-Control':'private, no-store','X-Content-Type-Options':'nosniff'};
const fail = (status:number) => NextResponse.json({}, {status,headers:privateHeaders});

export async function POST(req:NextRequest) {
  if (req.headers.get('origin') !== (process.env.DY_WEB_ORIGIN ?? req.nextUrl.origin)) return fail(403);
  const action = req.headers.get('x-media-action');
  const letter = req.headers.get('x-letter') ?? '';
  const file = req.headers.get('x-file') ?? '';
  const version = req.headers.get('x-version') ?? '';
  const type = req.headers.get('content-type') ?? '';
  const guest = action === 'guest';
  const upload = action === 'add';
  const remove = action === 'remove';
  if (!guest && !upload && !remove && action !== 'owner') return fail(400);
  if ((!guest && !uuid.test(letter)) || (!upload && !uuid.test(file))) return fail(400);
  const session = req.cookies.get(guest ? '__Host-dy-read' : '__Host-dy-owner')?.value;
  if (!session) return fail(401);
  const headers = new Headers();
  if (guest) headers.set('X-Reading-Token',session);
  else headers.set('Authorization','Bearer ' + session);
  if (remove || upload) {
    if (!/^[1-9][0-9]{0,17}$/.test(version)) return fail(400);
    headers.set('If-Match','"' + version + '"');
  }
  const path = guest ? 'reading-session/files/' + file
    : 'letters/' + letter + '/attachments' + (upload ? '' : '/' + file);
  const api = process.env.DY_API_ORIGIN ?? 'http://127.0.0.1:8080';
  try {
    let body: ArrayBuffer | undefined;
    if (upload) {
      if (!formats.includes(type)) return fail(400);
      const limit = (type.startsWith('image/') ? 5 : 10) * 1024 * 1024;
      const size = Number(req.headers.get('content-length'));
      if (!Number.isSafeInteger(size) || size < 1 || size > limit) return fail(413);
      body = await req.arrayBuffer();
      if (body.byteLength !== size) return fail(400);
      headers.set('Content-Type',type);
      for (const name of ['X-Upload-Id','X-Upload-Index','X-Upload-Total']) {
        const value=req.headers.get(name);
        if (value!==null) headers.set(name,value);
      }
    }
    const result = await fetch(api + '/api/v1/' + path,{
      method: upload ? 'POST' : remove ? 'DELETE' : 'GET', headers, body,
      redirect:'error', cache:'no-store', signal:AbortSignal.timeout(60000)
    });
    if (!result.ok) return fail(result.status);
    if (result.status===202 && upload) return NextResponse.json({}, {status:202,headers:privateHeaders});
    if (upload || remove) return NextResponse.json(await result.json(),{headers:privateHeaders});
    const mime = result.headers.get('content-type') ?? '';
    if (!formats.includes(mime)) return fail(502);
    return new Response(result.body,{headers:{...privateHeaders,'Content-Type':mime}});
  } catch {
    return fail(503);
  }
}

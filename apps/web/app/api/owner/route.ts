import { NextRequest, NextResponse } from 'next/server';

const cookie = '__Host-dy-owner';
const options = {httpOnly:true, secure:true, sameSite:'strict', path:'/'} as const;
const uuid = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i;
const routes = {
  login:['POST','auth/login'], register:['POST','auth/register'], verify:['POST','auth/verify'],
  forgot:['POST','auth/forgot-password'], reset:['POST','auth/reset-password'], logout:['POST','auth/logout'],
  exportData:['POST','me/export'], erase:['POST','me/delete'],
  profile:['GET','me/profile'], settings:['PATCH','me/profile'], activity:['GET','me/activity'],
  recipients:['GET','recipients?limit=100'], contact:['POST','recipients'],
  letters:['GET','letters?limit=100'], create:['POST','letters'], read:['GET','letters/:id'],
  editContact:['PATCH','recipients/:id'], removeContact:['DELETE','recipients/:id'], discard:['DELETE','letters/:id'],
  save:['PATCH','letters/:id'], access:['PUT','letters/:id/access'],
  reports:['GET','support/reports'], pause:['POST','support/reports/:id/pause'],
  report:['POST','letters/:id/reports'],
  publish:['POST','letters/:id/publish'], revoke:['POST','letters/:id/revoke']
} as const;

function reply(status:number, data:unknown = {}) {
  return NextResponse.json(data,{status, headers:{'Cache-Control':'private, no-store'}});
}

export async function POST(req: NextRequest) {
  if (req.headers.get('origin') !== (process.env.DY_WEB_ORIGIN ?? req.nextUrl.origin) ||
      req.headers.get('content-type')?.split(';')[0] !== 'application/json') return reply(403);
  const input = await req.json().catch(() => null);
  if (!input || typeof input.action !== 'string' || !Object.hasOwn(routes,input.action)) return reply(400);
  const {id, version, key, data, after} = input;
  const action = input.action as keyof typeof routes;
  const [method, template] = routes[action];
  const numeric = action==='editContact' || action==='removeContact';
  if (template.includes(':id') && (numeric ? !Number.isSafeInteger(id) || id<1 : typeof id !== 'string' || !uuid.test(id))) return reply(400);
  let path = template.replace(':id', id);
  if (after !== undefined) {
    if (action === 'letters' ? !uuid.test(after) : action !== 'recipients' || !Number.isSafeInteger(after))
      return reply(400);
    path += '&after=' + encodeURIComponent(after);
  }
  const headers = new Headers({'Content-Type':'application/json'});
  const session = req.cookies.get(cookie)?.value;
  if (!['login','register','verify','forgot','reset'].includes(action)) {
    if (!session) return reply(401);
    headers.set('Authorization', 'Bearer ' + session);
  }
  if (['discard','save','access','publish','revoke'].includes(action)) {
    if (!Number.isSafeInteger(version) || version < 1) return reply(400);
    headers.set('If-Match', '"' + version + '"');
  }
  if (['create','publish','revoke'].includes(action)) {
    if (typeof key !== 'string' || !uuid.test(key)) return reply(400);
    headers.set('Idempotency-Key', key);
  }
  let result: NextResponse;
  try {
    const api = process.env.DY_API_ORIGIN ?? 'http://127.0.0.1:8080';
    const upstream = await fetch(api + '/api/v1/' + path, {
      method, headers, redirect:'error', cache:'no-store', signal:AbortSignal.timeout(action==='exportData'?180000:15000),
      body: method === 'GET' ? undefined : JSON.stringify(data)
    });
    if (!upstream.ok) result = reply(upstream.status);
    else if (action==='exportData') return new NextResponse(upstream.body,{headers:{
      'Content-Type':'application/zip','Content-Disposition':'attachment; filename=doungyie.zip',
      'Cache-Control':'private, no-store','X-Content-Type-Options':'nosniff'
    }});
    else if (action === 'login') {
      const {accessToken} = await upstream.json();
      if (typeof accessToken !== 'string' || !/^[a-zA-Z0-9_-]{43}$/.test(accessToken)) return reply(502);
      result = reply(200);
      result.cookies.set(cookie,accessToken,{...options,maxAge:3600});
    } else result = reply(200,[202,204].includes(upstream.status) ? {} : await upstream.json());
  } catch {
    result = reply(503);
  }
  if (action === 'logout' || (action==='erase' && result.ok) || result.status === 401) result.cookies.set(cookie,'',{...options,maxAge:0});
  return result;
}

import { NextRequest, NextResponse } from 'next/server';

const cookie = '__Host-dy-read';
const options = {httpOnly: true, secure: true, sameSite: 'strict', path: '/'} as const;
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function reply(status: number, data: unknown = {}) {
  return NextResponse.json(data, {status, headers: {'Cache-Control': 'private, no-store'}});
}

export async function POST(req: NextRequest) {
  const origin = process.env.DY_WEB_ORIGIN ?? req.nextUrl.origin;
  if (req.headers.get('origin') !== origin ||
      req.headers.get('content-type')?.split(';')[0] !== 'application/json') return reply(403);
  const input = await req.json().catch(() => null);
  if (!input || typeof input !== 'object') return reply(400);
  const {action, id, value} = input;
  let path: string;
  let payload: Record<string,string> | undefined;
  let method = 'POST';
  const headers = new Headers({'Content-Type': 'application/json'});
  if (typeof value !== 'string' || value.length > 150) return reply(400);
  switch (action) {
    case 'lookup':
      path = 'lookup';
      payload = {code: value};
      break;
    case 'start':
      path = 'challenges';
      payload = {letterRef: value};
      break;
    case 'verify':
    case 'answer':
      if (typeof id !== 'string' || !uuid.test(id)) return reply(400);
      path = 'challenges/' + id + '/' + action;
      payload = action === 'verify' ? {proof: value} : {answer: value};
      break;
    case 'report':
      path = 'reading-session/reports';
      headers.set('X-Reading-Token', req.cookies.get(cookie)?.value ?? '');
      break;
    case 'read':
    case 'close':
      path = 'reading-session';
      method = action === 'read' ? 'GET' : 'DELETE';
      headers.set('X-Reading-Token', req.cookies.get(cookie)?.value ?? '');
      break;
    default: return reply(400);
  }

  let response: NextResponse;
  try {
    const api = process.env.DY_API_ORIGIN ?? 'http://127.0.0.1:8080';
    const upstream = await fetch(api + '/api/v1/' + path, {
      method, headers, body: JSON.stringify(payload), redirect: 'error',
      cache: 'no-store', signal: AbortSignal.timeout(10000)
    });
    if (!upstream.ok) {
      response = reply(upstream.status);
      const retry = upstream.headers.get('retry-after');
      if (retry) response.headers.set('Retry-After', retry);
    } else if (action === 'answer') {
      const {token} = await upstream.json();
      if (typeof token !== 'string' || !/^[a-zA-Z0-9_-]{43}$/.test(token)) return reply(502);
      response = reply(200);
      response.cookies.set(cookie, token, {...options, maxAge: 3600});
    } else {
      response = reply(200, action === 'close' || action === 'report' ? {} : await upstream.json());
    }
  } catch {
    response = reply(503);
  }
  if (action === 'close' || (action === 'read' && response.status === 401))
    response.cookies.set(cookie, '', {...options, maxAge: 0});
  return response;
}

export async function trigger(env, request = fetch) {
  const origin = new URL(env.DY_API_ORIGIN);
  if (origin.protocol !== 'https:' || origin.origin !== env.DY_API_ORIGIN ||
      !/^[a-f0-9]{64}$/.test(env.DY_CRON_SECRET)) {
    throw new Error('Invalid cron configuration');
  }
  const result = await request(new URL('/internal/release-due', origin), {
    method: 'POST',
    redirect: 'error',
    headers: {'X-DY-Cron': env.DY_CRON_SECRET},
    signal: AbortSignal.timeout(90000)
  });
  if (result.status !== 204) throw new Error('Release check failed: ' + result.status);
}

export default {
  async scheduled(event, env) {
    await trigger(env);
  }
};

import './style.css';

export const metadata = { title: 'DoungYie · Thư gửi lại', robots: {index: false, follow: false}, referrer: 'no-referrer' };

export default function Layout({ children }: { children: React.ReactNode }) {
  return <html lang="vi"><body>{children}</body></html>;
}

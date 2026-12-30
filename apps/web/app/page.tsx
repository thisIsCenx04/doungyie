export default function Home() {
  return <main>
    <header>DoungYie <small>Bản minh họa</small></header>
    <h1>Những lá thư<br/>A gửi lại.</h1>
    <p>Chọn tên của bạn để xem cách mở thư. Tất cả dữ liệu ở đây đều là ví dụ.</p>
    {['B','C','D','E','F'].map(name =>
      <details key={name}>
        <summary>Gửi {name}<span>Đã khóa</span></summary>
        <p>Với thư thật, bạn cần xác thực trước khi đọc. Bản minh họa chưa nhận câu trả lời.</p>
      </details>)}
  </main>;
}

import assert from 'node:assert/strict';

export async function senderFlow(browser, origin, password) {
  const page = await browser.newPage({viewport: {width: 390, height: 844}, timezoneId: 'Asia/Ho_Chi_Minh'});
  page.setDefaultTimeout(8000);
  const press = name => page.getByRole('button', {name, exact:true}).click();
  const fill = (name, value) => page.getByLabel(name, {exact:true}).fill(value);
  const visible = text => page.getByText(text, {exact:true}).first().waitFor();
  await page.goto(origin + '/letters');
  await fill('Email', 'sender@example.test');
  await fill('Mật khẩu', password);
  await press('Đăng nhập');
  await visible('Thư của tôi');
  const cookie = (await page.context().cookies()).find(c => c.name === '__Host-dy-owner');
  assert.ok(cookie?.httpOnly && cookie.secure && cookie.sameSite === 'Strict');
  await press('Viết thư');
  await fill('Tên gợi nhớ', 'Bạn B');
  await fill('Email người nhận', 'friend@example.test');
  await press('Thêm người nhận');
  await fill('Nhãn thư', 'Dành cho B');
  await fill('Nội dung', 'Kỷ niệm riêng <b>an toàn</b>');
  await press('Lưu nháp');
  await visible('Đã lưu nháp.');
  await page.getByLabel('Thêm ảnh hoặc ghi âm').setInputFiles({
    name:'example.png',mimeType:'image/png',buffer:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAC0lEQVR4nGNgQAYAAA4AAamRc7EAAAAASUVORK5CYII=','base64')
  });
  await visible('Đã cập nhật tệp.');
  await press('Xem ảnh');
  await page.waitForFunction(()=>document.querySelector('.media img')?.naturalWidth === 2);
  await press('Xem trước');
  await visible('Kỷ niệm riêng <b>an toàn</b>');
  for (const width of [360, 390, 768, 1440]) {
    await page.setViewportSize({width,height:844});
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    if (process.env.DY_PREVIEW_DIR) {
      await page.screenshot({path:process.env.DY_PREVIEW_DIR + '/preview-' + width + '.png',fullPage:true});
    }
  }
  await page.setViewportSize({width:390,height:844});
  assert.equal(await page.locator('article b').count(), 0);
  await fill('Câu hỏi kỷ niệm', 'Nơi gặp nhau?');
  await fill('Câu trả lời', 'Hà Nội');
  await press('Tạo mã riêng');
  await page.getByLabel('Tôi đã lưu mã riêng').check();
  await page.getByLabel('Hẹn giờ').check();
  await fill('Ngày và giờ mở', '2040-05-01T10:30');
  await press('Kiểm tra lịch gửi');
  await visible('Asia/Ho_Chi_Minh');
  await press('Xác nhận hẹn giờ');
  await visible('Đã hẹn');
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  await page.reload();
  await page.getByText('Dành cho B', {exact:true}).click();
  await visible('Asia/Ho_Chi_Minh');
  assert.equal(await page.locator('time').getAttribute('datetime'), '2040-05-01T03:30:00Z');
  await page.getByText('Gửi báo cáo cho hỗ trợ').click();
  await press('Yêu cầu kiểm tra');
  await visible('Đã gửi báo cáo cho bộ phận hỗ trợ.');
  await press('Thu hồi');
  await press('Xác nhận thu hồi');
  await visible('Đã thu hồi');
  await press('Lịch sử');
  await visible('Đã hẹn giờ');
  await visible('Đã thu hồi');
  assert.equal(await page.getByText(/friend@example|Kỷ niệm riêng/).count(), 0);
  await press('Đăng xuất');
  await page.getByLabel('Mật khẩu', {exact:true}).waitFor();
  assert.ok(!(await page.context().cookies()).some(c => c.name === '__Host-dy-owner'));
  await page.reload();
  await page.getByLabel('Mật khẩu', {exact:true}).waitFor();
  await page.goBack();
  assert.equal(await page.locator('article').count(), 0);
  await page.close();
}

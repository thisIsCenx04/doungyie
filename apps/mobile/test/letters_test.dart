import 'package:flutter_test/flutter_test.dart';
import 'package:doungyie/main.dart';

void main() {
  testWidgets('Thư chỉ hiện hướng dẫn khi chọn', (tester) async {
    await tester.pumpWidget(const DoungYie());
    expect(find.textContaining('Gửi '), findsNWidgets(5));
    expect(find.textContaining('Thư đang khóa'), findsNothing);
    for (final name in ['B', 'C', 'D', 'E', 'F']) {
      final label = find.text('Gửi $name');
      await tester.ensureVisible(label);
      await tester.tap(label);
      await tester.pumpAndSettle();
      expect(
        find.text('Thư đang khóa. Bạn cần xác thực trước khi đọc.'),
        findsOneWidget,
      );
      await tester.tap(label);
      await tester.pumpAndSettle();
      expect(find.textContaining('Thư đang khóa'), findsNothing);
    }
  });
}

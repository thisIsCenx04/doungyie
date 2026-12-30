import 'package:flutter_test/flutter_test.dart';
import 'package:doungyie/main.dart';

void main() {
  testWidgets('Thư chỉ hiện hướng dẫn khi chọn', (tester) async {
    await tester.pumpWidget(const DoungYie());
    expect(find.textContaining('Gửi '), findsNWidgets(5));
    expect(find.textContaining('Thư đang khóa'), findsNothing);
    await tester.tap(find.text('Gửi B'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Thư đang khóa'), findsOneWidget);
  });
}

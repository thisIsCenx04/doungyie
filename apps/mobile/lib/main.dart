import 'package:material_ui/material_ui.dart';

void main() => runApp(const DoungYie());

class DoungYie extends StatelessWidget {
  const DoungYie({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'DoungYie',
    theme: ThemeData(colorSchemeSeed: const Color(0xff28594c)),
    home: Scaffold(
      backgroundColor: const Color(0xfffaf6ed),
      appBar: AppBar(title: const Text('DoungYie')),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          const Text('Những lá thư A gửi lại', style: TextStyle(fontSize: 28)),
          const Text('Bản minh họa · Chưa nhận câu trả lời'),
          for (final name in ['B', 'C', 'D', 'E', 'F'])
            ExpansionTile(
              title: Text('Gửi $name'),
              leading: const Icon(Icons.lock_outline),
              children: const [ListTile(title: Text('Thư đang khóa. Bạn cần xác thực trước khi đọc.'))],
            ),
        ],
      ),
    ),
  );
}

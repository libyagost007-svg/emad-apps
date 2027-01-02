// صفحة رمز عمليات مخترعة بـ Flutter: /one (خانة واحدة خلف ستة مربعات) · /six (ست خانات) · /buy (مبلغ ثم ورقة الرمز، والخانتان سواء أمام لوحة المفاتيح)
import 'dart:ui';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void main() => runApp(const App());

class App extends StatelessWidget {
  const App({super.key});
  @override
  Widget build(BuildContext context) {
    final m = PlatformDispatcher.instance.defaultRouteName;
    Route<void> r() => MaterialPageRoute(builder: (_) => Directionality(textDirection: TextDirection.rtl, child: Page(mode: m)));
    return MaterialApp(onGenerateRoute: (_) => r(), onGenerateInitialRoutes: (_) => [r()]);
  }
}

class Page extends StatelessWidget {
  const Page({super.key, required this.mode});
  final String mode;
  @override
  Widget build(BuildContext context) => Scaffold(
      backgroundColor: const Color(0xFFEFF2F1),
      body: Padding(
          padding: const EdgeInsets.fromLTRB(24, 120, 24, 0),
          child: mode == '/buy'
              ? Column(children: [
                  const Text('كم تريد أن تدفع؟', style: TextStyle(fontSize: 20)),
                  TextField(keyboardType: TextInputType.number, decoration: const InputDecoration(border: OutlineInputBorder()), onChanged: (v) => debugPrint('field1=$v')),
                  const SizedBox(height: 20),
                  FilledButton(
                      onPressed: () {
                        debugPrint('next');
                        showModalBottomSheet<void>(context: context, isScrollControlled: true, builder: (_) => const SizedBox(height: 620, child: Padding(padding: EdgeInsets.all(24), child: One())));
                      },
                      child: const Text('متابعة')),
                ])
              : mode == '/six' ? const Six() : const One()));
}

const title = Padding(padding: EdgeInsets.only(bottom: 18), child: Text('أدخل رمز العمليات', style: TextStyle(fontSize: 22, color: Color(0xFF0E5A4F), fontWeight: FontWeight.w700)));

Widget box(Widget? c) => Container(width: 46, height: 54, margin: const EdgeInsets.all(4), alignment: Alignment.center,
    decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(12), border: Border.all(color: const Color(0xFFC6D3D0))), child: c);

class One extends StatefulWidget {
  const One({super.key});
  @override
  State<One> createState() => _One();
}

class _One extends State<One> {
  final c = TextEditingController();
  @override
  Widget build(BuildContext context) => Column(children: [
        title,
        Directionality(
            textDirection: TextDirection.ltr,
            child: Stack(alignment: Alignment.center, children: [
              Row(mainAxisAlignment: MainAxisAlignment.center, children: [for (var i = 0; i < 6; i++) box(i < c.text.length ? const Text('•', style: TextStyle(fontSize: 26)) : null)]),
              Opacity(opacity: 0.01, child: SizedBox(width: 320, child: TextField(controller: c, autofocus: true, keyboardType: TextInputType.number, showCursor: false,
                  inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(6)], onChanged: (v) => setState(() => debugPrint('code=$v'))))),
            ])),
        const SizedBox(height: 20),
        FilledButton(onPressed: () => debugPrint('pressed'), child: const Text('تأكيد')),
      ]);
}

class Six extends StatefulWidget {
  const Six({super.key});
  @override
  State<Six> createState() => _Six();
}

class _Six extends State<Six> {
  final c = List.generate(6, (_) => TextEditingController());
  final f = List.generate(6, (_) => FocusNode());
  @override
  Widget build(BuildContext context) => Column(children: [
        title,
        Directionality(
            textDirection: TextDirection.ltr,
            child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
              for (var i = 0; i < 6; i++)
                box(TextField(controller: c[i], focusNode: f[i], autofocus: i == 0, textAlign: TextAlign.center, keyboardType: TextInputType.number,
                    decoration: const InputDecoration(border: InputBorder.none, counterText: ''), maxLength: 1, onChanged: (v) {
                  debugPrint('code=${c.map((x) => x.text).join()}');
                  if (v.length == 1 && i < 5) f[i + 1].requestFocus();
                })),
            ])),
        const SizedBox(height: 20),
        FilledButton(onPressed: () => debugPrint('pressed'), child: const Text('تأكيد')),
      ]);
}

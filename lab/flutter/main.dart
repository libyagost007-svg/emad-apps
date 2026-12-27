// صفحة دخول مخترعة بـ Flutter. المسار الأول يختار النوع: /plain (كما يكتبها أغلب المبرمجين) · /off (autofillHints: null) · /hints (مجموعة بتصريح)
import 'dart:ui';
import 'package:flutter/material.dart';

void main() => runApp(const App());

class App extends StatelessWidget {
  const App({super.key});
  @override
  Widget build(BuildContext context) {
    final m = PlatformDispatcher.instance.defaultRouteName;
    return MaterialApp(onGenerateRoute: (_) => MaterialPageRoute(builder: (_) => Directionality(textDirection: TextDirection.rtl, child: Login(mode: m))),
        onGenerateInitialRoutes: (_) => [MaterialPageRoute(builder: (_) => Directionality(textDirection: TextDirection.rtl, child: Login(mode: m)))]);
  }
}

class Login extends StatelessWidget {
  const Login({super.key, required this.mode});
  final String mode;
  @override
  Widget build(BuildContext context) {
    final off = mode == '/off', hints = mode == '/hints';
    Iterable<String>? h(String x) => off ? null : hints ? [x] : const <String>[];
    final body = Column(children: [
      TextField(keyboardType: TextInputType.phone, autofillHints: h(AutofillHints.telephoneNumber),
          decoration: const InputDecoration(labelText: 'رقم الهاتف', border: OutlineInputBorder(), prefixIcon: Icon(Icons.phone_android)),
          onChanged: (v) => debugPrint('field1=$v')),
      const SizedBox(height: 20),
      TextField(obscureText: true, autofillHints: h(AutofillHints.password),
          decoration: const InputDecoration(labelText: 'كلمة المرور', border: OutlineInputBorder(), prefixIcon: Icon(Icons.lock)),
          onChanged: (v) => debugPrint('field2=$v')),
    ]);
    return Scaffold(body: Padding(padding: const EdgeInsets.fromLTRB(24, 160, 24, 0), child: hints ? AutofillGroup(child: body) : body));
  }
}

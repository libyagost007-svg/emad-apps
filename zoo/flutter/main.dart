// صفحات مخترعة بـ Flutter، خانة في كل صفحة كما يصفها الاختبار
import 'dart:convert';
import 'dart:ui';
import 'package:flutter/material.dart';

void main() => runApp(const App());

class App extends StatelessWidget {
  const App({super.key});
  @override
  Widget build(BuildContext context) {
    final r = PlatformDispatcher.instance.defaultRouteName;
    Map<String, dynamic> k = {};
    try { k = jsonDecode(utf8.decode(base64Url.decode(r.substring(3)))) as Map<String, dynamic>; } catch (_) {}
    Route<void> p() => MaterialPageRoute(builder: (_) => Directionality(textDirection: TextDirection.rtl, child: Host(k)));
    return MaterialApp(onGenerateRoute: (_) => p(), onGenerateInitialRoutes: (_) => [p()]);
  }
}

class Host extends StatefulWidget {
  const Host(this.k, {super.key});
  final Map<String, dynamic> k;
  @override
  State<Host> createState() => _Host();
}

class _Host extends State<Host> {
  @override
  void initState() {
    super.initState();
    if (widget.k['b'] != null) {
      Future.delayed(const Duration(milliseconds: 500), () {
        if (mounted) showModalBottomSheet<void>(context: context, isScrollControlled: true, builder: (_) => SizedBox(height: 620, child: Padding(padding: const EdgeInsets.all(24), child: One(widget.k))));
      });
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
      body: Padding(
          padding: const EdgeInsets.fromLTRB(24, 110, 24, 0),
          child: widget.k['b'] == null
              ? One(widget.k)
              : Column(children: [Text('${widget.k['b']}', style: const TextStyle(fontSize: 20)), TextField(controller: TextEditingController(text: '250'), keyboardType: TextInputType.number)])));
}

class Drawn extends CustomPainter {
  Drawn(this.t);
  final String t;
  @override
  void paint(Canvas c, Size s) => (TextPainter(text: TextSpan(text: t, style: const TextStyle(fontSize: 22, color: Colors.black)), textDirection: TextDirection.rtl)..layout()).paint(c, Offset.zero);
  @override
  bool shouldRepaint(Drawn o) => false;
}

class One extends StatelessWidget {
  const One(this.k, {super.key});
  final Map<String, dynamic> k;
  @override
  Widget build(BuildContext context) {
    final y = switch (k['y']) { 'decimal' => const TextInputType.numberWithOptions(decimal: true), 'phone' => TextInputType.phone, _ => TextInputType.number };
    final six = k['q'] == 'six';
    return Column(children: [
      if (k['t'] != null) k['d'] == null ? Text('${k['t']}', style: const TextStyle(fontSize: 22)) : CustomPaint(size: const Size(300, 40), painter: Drawn('${k['t']}')),
      if (k['s'] != null) Text('${k['s']}'),
      Directionality(
          textDirection: TextDirection.ltr,
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (var i = 0; i < (six ? 6 : 1); i++)
              SizedBox(width: six ? 46 : 320, child: TextField(autofocus: i == 0, keyboardType: y, obscureText: k['y'] == 'pin', maxLength: six ? 1 : k['q'] == 'one' ? 6 : null, decoration: InputDecoration(hintText: k['h'] as String?, counterText: ''))),
          ])),
      if (k['u'] != null) Text('${k['u']}'),
      FilledButton(onPressed: () {}, child: const Text('متابعة')),
    ]);
  }
}

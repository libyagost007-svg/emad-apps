package com.whatsapp;
import android.content.*;
/** ضغطة على رسالة في الأداة: في واتساب الحقيقي تفتح المحادثة وتعلّمها مقروءة. الاختبار يتأكد إنها ما تصير أبدًا. */
public class Clicked extends BroadcastReceiver { @Override public void onReceive(Context c, Intent i) { Data.p(c).edit().putInt("clicks", Data.p(c).getInt("clicks", 0) + 1).commit(); } }

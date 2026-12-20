package android.os; public class SystemClock { public static volatile long ms; public static long elapsedRealtime(){return ms;} public static long elapsedRealtimeNanos(){return ms*1000000L;} }

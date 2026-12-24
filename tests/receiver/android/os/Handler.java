package android.os;
public class Handler {
 // The optional mode reader posts from a real thread while tests drain this queue.
 private static final java.util.concurrent.ConcurrentLinkedQueue<Runnable> q=new java.util.concurrent.ConcurrentLinkedQueue<>();
 public Handler(){} public Handler(Object l){}
 public boolean post(Runnable r){ q.add(r); return true; } public void removeCallbacks(Runnable r){q.remove(r);}
 public static void drain(){Runnable r; while((r=q.poll())!=null) r.run();}
}

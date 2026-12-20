package android.os;
public class Handler {
 public Handler(){} public Handler(Object l){} static java.util.ArrayDeque<Runnable> q=new java.util.ArrayDeque<>();
 public boolean post(Runnable r){ q.add(r); return true; } public void removeCallbacks(Runnable r){q.remove(r);}
 public static void drain(){while(!q.isEmpty()) q.remove().run();}
}

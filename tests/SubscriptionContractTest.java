package one.ndash;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Normal registration requires an exact paired, instance, void attach and detach. */
public final class SubscriptionContractTest {
    public interface Callback { void onGearStatusInfoChanged(int a,int b); }
    public interface Exact { void registerBCMListener(Callback c,Object t); void unregisterBCMListener(Callback c,Object t); }
    public interface ReceiverDetach { void registerBCMListener(Callback c,Object t); void unregisterBCMListener(Callback c); }
    public interface TokenDetach { void registerBCMListener(Callback c,Object t); void unregisterBCMListener(Object t); }
    public interface Unauthorized { boolean registerBCMListener(Callback c,Object t); void unregisterBCMListener(Callback c); }
    public interface OnlyRegister { void registerBCMListener(Callback c,Object t); }
    public interface Wrong { void registerBCMListener(Object t); void unregisterBCMListener(Object t); }
    public interface Lookalike { void registerListener(Callback c,Object t); void unregisterListener(Callback c,Object t); }
    public interface Ambiguous { void registerBCMListener(Callback c,Object t); void unregisterBCMListener(Callback c); void unregisterBCMListener(Object t); }
    public static void main(String[] x) throws Exception {
        Class<?> c;
        try { c=Class.forName("one.ndash.SubscriptionContract"); }
        catch(ClassNotFoundException e){ throw new AssertionError("Optional survey must require a verified paired lifecycle",e); }
        Method bind=c.getDeclaredMethod("bcm",Class.class,Class.class,Class.class);bind.setAccessible(true);
        for(Class<?> supported:new Class<?>[]{Exact.class,ReceiverDetach.class,TokenDetach.class}) {
            if(bind.invoke(null,supported,Callback.class,Object.class)==null)throw new AssertionError("known lifecycle not recognized");
        }
        for(Class<?> unsupported:new Class<?>[]{OnlyRegister.class,Wrong.class,Lookalike.class,Unauthorized.class,Ambiguous.class}) {
            try {bind.invoke(null,unsupported,Callback.class,Object.class);throw new AssertionError("unsafe or ambiguous transport accepted: "+unsupported);}
            catch(InvocationTargetException e){if(!(e.getCause() instanceof NoSuchMethodException))throw e;}
        }
        System.out.println("PASS BCM service signatures require matching passive register and cleanup, no name probing");
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import one.ndash.ListenerEvidence.Feed;
import one.ndash.ListenerEvidence.State;

/** Optional BCM receive subscription using the radio's own typed Binder APIs, not raw service calls. */
final class BcmSurvey implements DiagSurvey.Subscription {
    private static final String SERVICE="com.hkmc.micom.bcm";
    private static final String API="com.hkmc.bcm.IBCMService";
    private static final String CALLBACK="com.hkmc.bcm.IBCMListener";
    private static final ThreadPoolExecutor WORKER=new ThreadPoolExecutor(0,1,15L,TimeUnit.SECONDS,new SynchronousQueue<Runnable>());
    // Do not create a second registration after uncertain teardown in the same process.
    private static volatile boolean cleanupFailed;

    private final ListenerEvidence survey;
    private final CountDownLatch stopped=new CountDownLatch(1);
    BcmSurvey(ListenerEvidence survey) { this.survey=survey; }
    @Override public void start(ClassLoader loader) {
        if (cleanupFailed) { survey.state(Feed.BCM,State.FAILED);return; }
        survey.state(Feed.BCM,State.OPENING);
        try { WORKER.execute(() -> run(loader)); }
        catch(RejectedExecutionException active) { survey.state(Feed.BCM,State.BUSY); }
    }
    @Override public void close() { stopped.countDown(); }
    private boolean open() { return stopped.getCount()!=0; }

    private void run(ClassLoader loader) {
        Link link=null;
        boolean attempted=false;
        try {
            if (!open() || cleanupFailed) return;
            link=bind(loader);
            if (!open()) return;
            attempted=true;
            link.contract.attach.invoke(link.service,link.listener,link.token);
            if (open()) survey.state(Feed.BCM,State.LISTENING);
            stopped.await(AdvancedLog.LIMIT_MS+1000L,TimeUnit.MILLISECONDS);
        } catch (Missing unavailable) { survey.state(Feed.BCM,State.UNAVAILABLE); }
        catch (SecurityException denied) { survey.state(Feed.BCM,State.DENIED); }
        catch (InvocationTargetException refused) {
            survey.state(Feed.BCM,refused.getCause() instanceof SecurityException ? State.DENIED : State.FAILED);
            // A denied registration did not establish authority to call a cleanup method.
            if (refused.getCause() instanceof SecurityException) attempted=false;
        } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        catch (ReflectiveOperationException | LinkageError incompatible) {
            survey.state(Feed.BCM,State.INCOMPATIBLE);
        } catch (RuntimeException | RemoteException failed) { survey.state(Feed.BCM,State.FAILED); }
        finally {
            close();
            if (attempted && link != null) {
                try { link.release(); }
                catch (ReflectiveOperationException | RuntimeException | LinkageError unresolved) {
                    cleanupFailed=true;
                }
            }
        }
    }

    private Link bind(ClassLoader loader) throws ReflectiveOperationException, RemoteException, Missing {
        Class<?> api=Class.forName(API,false,loader), cb=Class.forName(CALLBACK,false,loader);
        Class<?> svcStub=Class.forName(API+"$Stub",false,loader), cbStub=Class.forName(CALLBACK+"$Stub",false,loader);
        if (!IInterface.class.isAssignableFrom(api) || !IInterface.class.isAssignableFrom(cb)) throw new NoSuchMethodException("Not stock Binder interfaces");
        SubscriptionContract contract=SubscriptionContract.bcm(api,cb,IBinder.class);
        Method listenerFactory=asInterface(cbStub,cb), serviceFactory=asInterface(svcStub,api);
        Map<Integer,Callback> entries=callbacks(cb,cbStub);
        boolean hasTelemetry=false;
        for (Callback m:entries.values()) hasTelemetry |= m.arity>=0;
        if (!hasTelemetry) throw new NoSuchMethodException("No compatible telemetry callback");
        Class<?> sm=Class.forName("android.os.ServiceManager");
        Object binder=sm.getMethod("checkService",String.class).invoke(null,SERVICE);
        if (binder==null) throw new Missing();
        if (!(binder instanceof IBinder) || !API.equals(((IBinder)binder).getInterfaceDescriptor())) throw new NoSuchMethodException("Unexpected BCM descriptor");
        Object service=serviceFactory.invoke(null,binder);
        Receiver receiver=new Receiver(entries);
        Object listener=listenerFactory.invoke(null,receiver);
        if (!api.isInstance(service) || !cb.isInstance(listener) || ((IInterface)listener).asBinder()!=receiver) {
            throw new NoSuchMethodException("Unexpected BCM registration endpoint");
        }
        return new Link(service,listener,new Binder(),contract);
    }

    private static Method asInterface(Class<?> stub,Class<?> api) throws NoSuchMethodException {
        Method m=stub.getMethod("asInterface",IBinder.class);
        if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType()!=api) throw new NoSuchMethodException("Bad Binder factory");
        return m;
    }

    /** Callback delivery numbers come from the local stub declaration, never a different car's table. */
    private static Map<Integer,Callback> callbacks(Class<?> cb,Class<?> stub) throws NoSuchMethodException,IllegalAccessException {
        Map<Integer,Callback> result=new HashMap<>();
        for (Method m:cb.getMethods()) {
            if (!m.getName().startsWith("on") || m.getReturnType()!=void.class || Modifier.isStatic(m.getModifiers())) continue;
            Field f;
            try {f=stub.getDeclaredField("TRANSACTION_"+m.getName());}catch(NoSuchFieldException absent){continue;}
            if (f.getType()!=int.class || !Modifier.isStatic(f.getModifiers()) || !Modifier.isFinal(f.getModifiers())) continue;
            f.setAccessible(true); // Local AIDL constant only; does not change access to the OEM service.
            int code=f.getInt(null);
            if (code<IBinder.FIRST_CALL_TRANSACTION || code>IBinder.LAST_CALL_TRANSACTION || result.containsKey(code)) {
                throw new NoSuchMethodException("Ambiguous BCM callback ABI");
            }
            int arity=ListenerEvidence.arity(Feed.BCM,m.getName());
            if (arity>0) {
                Class<?>[] args=m.getParameterTypes();
                if(args.length!=arity) arity=-1;
                else for(Class<?> type:args) if(type!=int.class) arity=-1;
            }
            // Recognized non-telemetry callbacks are acknowledged without reading or retaining their payload.
            result.put(code,new Callback(m.getName(),arity));
        }
        return result;
    }

    private final class Receiver extends Binder {
        private final Map<Integer,Callback> entries;
        Receiver(Map<Integer,Callback> entries) { this.entries=entries;attachInterface(null,CALLBACK); }
        @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags) throws RemoteException {
            long at=SystemClock.elapsedRealtime();
            Callback field=entries.get(code);
            if(field==null) return super.onTransact(code,data,reply,flags);
            data.enforceInterface(CALLBACK);
            if(open() && field.arity>=0) {
                if(field.arity==0) survey.receive(Feed.BCM,field.name,at,null,null);
                else if(data.dataAvail()==field.arity*4) {
                    int a=data.readInt();
                    Integer b=field.arity==2 ? data.readInt() : null;
                    survey.receive(Feed.BCM,field.name,at,a,b);
                }
            }
            if(reply!=null)reply.writeNoException();
            return true;
        }
    }
    private static final class Callback {
        final String name; final int arity;
        Callback(String name,int arity){this.name=name;this.arity=arity;}
    }
    private static final class Link {
        final Object service,listener; final IBinder token; final SubscriptionContract contract;
        Link(Object s,Object l, IBinder t, SubscriptionContract c){service=s;listener=l;token=t;contract=c;}
        void release() throws ReflectiveOperationException {
            if(contract.releaseKind==0) contract.detach.invoke(service,listener,token);
            else contract.detach.invoke(service,contract.releaseKind==1 ? listener : token);
        }
    }
    private static final class Missing extends Exception { }
}

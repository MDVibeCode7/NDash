package one.ndash;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Uses the same byte-for-byte, direct USB export writer as the UI, over an isolated mount-table fixture. */
public final class UsbContractTest {
    static void require(boolean value,String m){if(!value)throw new AssertionError(m);}
    public static void main(String[] args) throws Exception {
        File storage=new File(args[0]).getCanonicalFile();
        File usb=new File(storage,"usb0"), also=new File(storage,"usb1");
        require(usb.mkdir() && also.mkdir(),"isolated USB folders");
        GearFeedback feedback=new GearFeedback();
        feedback.startAdvanced(OctaneEvidence.Phase.UNMARKED,OctaneEvidence.CalibrationNote.UNKNOWN,"fixture","fixture",100,"one.ndash",1);
        feedback.stop(300,GearFeedback.End.USER);
        String text=DiagReport.finish(feedback.text(),new ListenerEvidence(100).seal(300),"issue");
        require(DiagReport.complete(text),"real V10 fixture");
        Class<?> type;
        try { type=Class.forName("one.ndash.GearUsbExport"); }
        catch (ClassNotFoundException absent) { throw new AssertionError("No isolated V10 USB writer yet",absent); }
        Class<?> mount=Class.forName(type.getName()+"$MountTable"), dirs=Class.forName(type.getName()+"$AppDirectories"), guard=Class.forName(type.getName()+"$SaveGuard");
        Class<?> refused=Class.forName(type.getName()+"$Unavailable");
        Constructor<?> refuse=refused.getDeclaredConstructor(String.class);refuse.setAccessible(true);
        AtomicInteger checks=new AtomicInteger(), reads=new AtomicInteger();
        AtomicReference<String> record=new AtomicReference<>(mount(usb,"14","rw"));
        Constructor<?> create=type.getDeclaredConstructor(File.class,mount,String.class);create.setAccessible(true);
        Object mounts=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{mount},(o,m,a)->{reads.incrementAndGet();return new BufferedReader(new StringReader(record.get()));});
        Object sink=create.newInstance(storage,mounts,"one.ndash");
        Method save=type.getDeclaredMethod("saveReport",String.class,dirs,guard);save.setAccessible(true);
        Object folders=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{dirs},(o,m,a)->new File[0]);
        Object active=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{guard},(o,m,a)->{checks.incrementAndGet();return null;});
        String name=(String)save.invoke(sink,text,folders,active);
        require(name.startsWith("NDash-advanced-v10-") && name.endsWith(".txt"),"regular V10 USB filename missing: "+name);
        File output=new File(usb,name);
        byte[] expected=text.getBytes(StandardCharsets.UTF_8);
        require(Arrays.equals(expected,Files.readAllBytes(output.toPath())),"USB bytes differ from the reviewed V10 report");
        int before=reads.get();
        Object lost=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{guard},(o,m,a)->{throw (Throwable)refuse.newInstance("Park ended");});
        rejects(save,sink,text,folders,lost);
        require(reads.get()==before,"revoked consent touched USB before the guard");
        rejects(save,sink,text+"garbage",folders,active);
        require(reads.get()==before,"incomplete V10 started USB I/O");
        AtomicInteger lapsing=new AtomicInteger();
        Object late=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{guard},(o,m,a)->{if(lapsing.incrementAndGet()>=7)throw (Throwable)refuse.newInstance("Park ended");return null;});
        rejects(save,sink,text,folders,late);
        require(usb.list().length==1 && Arrays.equals(expected,Files.readAllBytes(output.toPath())),"revocation left a partial file or changed a previous report");
        record.set(mount(usb,"14","rw")+mount(also,"33","rw"));rejects(save,sink,text,folders,active);
        record.set(mount(usb,"14","ro"));rejects(save,sink,text,folders,active);
        record.set("");rejects(save,sink,text,folders,active);
        require(also.list().length==0 && usb.list().length==1,"failed USB selection touched a destination");
        System.out.println("PASS V10 USB byte readback, no/ambiguous/read-only mount and early/late consent revocation");
    }
    static String mount(File f,String id,String flags){return id+" 2 8:1 / "+f.getPath().replace(" ","\\040")+" "+flags+" - vfat /dev/fixture "+flags+"\n";}
    static void rejects(Method m,Object x,Object...args)throws Exception{
        try{m.invoke(x,args);throw new AssertionError("unavailable export did not refuse");}
        catch(InvocationTargetException e){if(!(e.getCause() instanceof IOException)) throw e;}
    }
}

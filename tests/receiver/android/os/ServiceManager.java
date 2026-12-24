package android.os;

/** Host-only registry: never available in the app. */
public final class ServiceManager {
    public static IBinder bcm;
    public static int checks;
    public static boolean denied;
    public static IBinder checkService(String name) {
        ++checks;
        if (!"com.hkmc.micom.bcm".equals(name)) throw new AssertionError(name);
        if (denied) throw new SecurityException();
        return bcm;
    }
}

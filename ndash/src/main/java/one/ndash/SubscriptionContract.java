// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Descriptors discovered elsewhere are leads; only known typed, detachable lifecycles are callable. */
final class SubscriptionContract {
    final Method attach, detach;
    final int releaseKind;
    private SubscriptionContract(Method attach, Method detach, int releaseKind) {
        this.attach=attach;this.detach=detach;this.releaseKind=releaseKind;
    }
    static SubscriptionContract bcm(Class<?> api, Class<?> callback, Class<?> token) throws NoSuchMethodException {
        if (!api.isInterface() || !callback.isInterface()) throw new NoSuchMethodException("Expected listener interfaces");
        Method attach = exact(api,"registerBCMListener",callback,token);
        Method pair = optional(api,"unregisterBCMListener",callback,token);
        if (pair != null) return new SubscriptionContract(attach,pair,0);
        Method receiver = optional(api,"unregisterBCMListener",callback);
        Method owner = optional(api,"unregisterBCMListener",token);
        if ((receiver == null) == (owner == null)) throw new NoSuchMethodException("No unambiguous BCM cleanup");
        return new SubscriptionContract(attach,receiver != null ? receiver : owner,receiver != null ? 1 : 2);
    }
    private static Method optional(Class<?> c, String name, Class<?>...args) throws NoSuchMethodException {
        try { c.getMethod(name,args); } catch(NoSuchMethodException absent) { return null; }
        return exact(c,name,args);
    }
    private static Method exact(Class<?> c, String name, Class<?>...args) throws NoSuchMethodException {
        Method m=c.getMethod(name,args);
        if (m.getReturnType()!=void.class || Modifier.isStatic(m.getModifiers()) || !Modifier.isPublic(m.getModifiers())) {
            throw new NoSuchMethodException("Incompatible listener lifecycle");
        }
        return m;
    }
}

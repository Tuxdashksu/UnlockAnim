package de.robv.android.xposed;
public abstract class XC_MethodHook extends de.robv.android.xposed.callbacks.XCallback {
  public static final class MethodHookParam extends de.robv.android.xposed.callbacks.XCallback.Param { public Object thisObject; public Object[] args; public void setResult(Object o) {} }
  protected void beforeHookedMethod(MethodHookParam p) throws Throwable {}
  protected void afterHookedMethod(MethodHookParam p) throws Throwable {}
}

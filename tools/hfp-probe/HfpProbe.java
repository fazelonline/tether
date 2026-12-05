import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Shell-only HFP diagnostic. No calling, contacts, SMS, or changes to other devices. */
public final class HfpProbe {
  static final int PROFILE=16;
  static final String NAME="Nothing Phone (2a)";
  static final Class<?>[] NONE=new Class<?>[0];
  static Class<?> cls(String s) throws Exception { return Class.forName(s); }
  static Object call(Object o,String n,Class<?>[] sig,Object... args) throws Exception {
    try { Method m=o.getClass().getMethod(n,sig); m.setAccessible(true); return m.invoke(o,args); }
    catch(InvocationTargetException e){ throw new Exception(n,e.getCause()); }
  }
  static Object stat(Class<?> c,String n,Class<?>[] sig,Object... args) throws Exception {
    try { Method m=c.getMethod(n,sig); m.setAccessible(true); return m.invoke(null,args); }
    catch(InvocationTargetException e){ throw new Exception(n,e.getCause()); }
  }
  static String state(int n){return n==0?"DISCONNECTED":n==1?"CONNECTING":n==2?"CONNECTED":n==3?"DISCONNECTING":"UNKNOWN("+n+")";}
  public static void main(String[] args) {
    try { run(args); } catch(Throwable e){e.printStackTrace(); System.exit(5);}
  }
  static void run(String[] args) throws Exception {
    String action=args.length==0?"status":args[0];
    if(args.length>1 || !Arrays.asList("status","connect","disconnect","disable").contains(action)){
      System.err.println("Usage: HfpProbe [status|connect|disconnect|disable]"); System.exit(2);
    }
    int uid=(Integer)stat(cls("android.os.Process"),"myUid",NONE);
    if(uid!=2000){System.err.println("Requires shell UID 2000; got "+uid); System.exit(2);}
    Class<?> looper=cls("android.os.Looper");
    if(stat(looper,"myLooper",NONE)==null)stat(looper,"prepareMainLooper",NONE);
    Object thread=stat(cls("android.app.ActivityThread"),"systemMain",NONE);
    Object sys=call(thread,"getSystemContext",NONE);
    Object shell=call(sys,"createPackageContext",new Class<?>[]{String.class,int.class},"com.android.shell",0);
    // Construct a standalone context for the actual calling UID's own package,
    // rather than inheriting the system context's "android" attribution.
    Object ai=call(shell,"getApplicationInfo",NONE);
    int packageUid=ai.getClass().getField("uid").getInt(ai);
    if(packageUid!=uid)throw new IllegalStateException("Shell package UID mismatch: "+packageUid);
    Object ctx=shell;
    if(!"com.android.shell".equals(call(shell,"getOpPackageName",NONE))){
      Class<?> impl=cls("android.app.ContextImpl");
      Field f=impl.getDeclaredField("mPackageInfo");
      f.setAccessible(true);
      Object loaded=f.get(shell);
      Method create;
      try{
        create=impl.getDeclaredMethod("createAppContext",cls("android.app.ActivityThread"),cls("android.app.LoadedApk"),String.class);
        create.setAccessible(true);
        ctx=create.invoke(null,thread,loaded,"com.android.shell");
      }catch(NoSuchMethodException e){
        create=impl.getDeclaredMethod("createAppContext",cls("android.app.ActivityThread"),cls("android.app.LoadedApk"));
        create.setAccessible(true);
        ctx=create.invoke(null,thread,loaded);
      }
    }
    Object attribution=call(ctx,"getAttributionSource",NONE);
    System.out.println("attribution uid="+call(attribution,"getUid",NONE)+" package="+call(attribution,"getPackageName",NONE));
    if(!"com.android.shell".equals(call(ctx,"getOpPackageName",NONE)) ||
       !"com.android.shell".equals(call(attribution,"getPackageName",NONE)) ||
       !Integer.valueOf(uid).equals(call(attribution,"getUid",NONE)))
      throw new IllegalStateException("Shell context attribution mismatch; no Bluetooth changes made.");
    Class<?> context=cls("android.content.Context"),device=cls("android.bluetooth.BluetoothDevice");
    Class<?> listener=cls("android.bluetooth.BluetoothProfile$ServiceListener"),profile=cls("android.bluetooth.BluetoothProfile");
    System.out.println("HFP Probe 0.4 | uid="+uid+" package="+call(ctx,"getPackageName",NONE)+" opPackage="+call(ctx,"getOpPackageName",NONE));
    // app_process is not a normal application launched from zygote; framework
    // initializers may not have supplied this process-local service registry.
    Class<?> init=cls("android.bluetooth.BluetoothFrameworkInitializer");
    Class<?> bsm=cls("android.os.BluetoothServiceManager");
    Object registry=stat(init,"getBluetoothServiceManager",NONE);
    System.out.println("BluetoothServiceManager initial="+(registry!=null));
    if(registry==null){
      Constructor<?> ctor=bsm.getDeclaredConstructor();ctor.setAccessible(true);
      stat(init,"setBluetoothServiceManager",new Class<?>[]{bsm},ctor.newInstance());
      registry=stat(init,"getBluetoothServiceManager",NONE);
      System.out.println("BluetoothServiceManager initialized="+(registry!=null));
    }
    Object binder=stat(cls("android.os.ServiceManager"),"checkService",new Class<?>[]{String.class},"bluetooth_manager");
    System.out.println("bluetooth_manager binder="+(binder!=null));
    if(binder!=null)System.out.println("binder alive="+call(binder,"isBinderAlive",NONE));
    if(registry!=null){
      Object registerer=call(registry,"getBluetoothManagerServiceRegisterer",NONE);
      Object registeredBinder=call(registerer,"get",NONE);
      System.out.println("Bluetooth registerer binder="+(registeredBinder!=null));
    }
    Object mgr=call(ctx,"getSystemService",new Class<?>[]{String.class},"bluetooth");
    if(mgr==null){System.err.println("BluetoothManager unavailable");System.exit(2);}
    Object adapter=call(mgr,"getAdapter",NONE);
    if(adapter==null){
      System.out.println("Manager adapter null; trying createAdapter with verified Shell attribution");
      adapter=stat(cls("android.bluetooth.BluetoothAdapter"),"createAdapter",new Class<?>[]{cls("android.content.AttributionSource")},attribution);
    }
    if(adapter==null){System.err.println("BluetoothAdapter still null; no Bluetooth changes made");System.exit(2);}
    final Object activeAdapter=adapter;
    Object state=call(adapter,"getState",NONE);
    Object enabled=call(adapter,"isEnabled",NONE);
    System.out.println("adapter="+adapter.getClass().getName()+" state="+state+" enabled="+enabled);
    if(!Boolean.TRUE.equals(enabled)){System.err.println("Adapter reports disabled (state 10=OFF, 11=TURNING_ON, 12=ON, 13=TURNING_OFF). No Bluetooth changes made.");System.exit(2);}
    Set<?> bonded=(Set<?>)call(adapter,"getBondedDevices",NONE);
    ArrayList<Object> matches=new ArrayList<>();
    for(Object d:bonded)if(NAME.equals(call(d,"getName",NONE)))matches.add(d);
    if(matches.size()!=1){System.err.println("Expected exactly one paired "+NAME+"; found "+matches.size()+". No changes made.");System.exit(2);}
    Object target=matches.get(0);
    CompletableFuture<Object> ready=new CompletableFuture<>();
    Object cb=Proxy.newProxyInstance(listener.getClassLoader(),new Class<?>[]{listener},(p,m,a)->{
      switch(m.getName()){
        case "onServiceConnected": if(((Integer)a[0])==PROFILE)ready.complete(a[1]);break;
        case "toString":return "HfpProbeListener";
        case "hashCode":return System.identityHashCode(p);
        case "equals":return p==a[0];
      }return null;
    });
    Object requested=call(adapter,"getProfileProxy",new Class<?>[]{context,listener,int.class},ctx,cb,PROFILE);
    System.out.println("profile="+PROFILE+" proxyRequested="+requested+" action="+action);
    if(!Boolean.TRUE.equals(requested))System.exit(3);
    Thread worker=new Thread(()->{
      Object hf=null;int code=0;
      try{
        hf=ready.get(12,TimeUnit.SECONDS);
        System.out.println("proxy="+hf.getClass().getName());
        Class<?>[] sig={device};
        int policy=(Integer)call(hf,"getConnectionPolicy",sig,target);
        int before=(Integer)call(hf,"getConnectionState",sig,target);
        System.out.println("before policy="+policy+" state="+state(before));
        if(action.equals("connect") && before!=2){
          Object ok=call(hf,"setConnectionPolicy",new Class<?>[]{device,int.class},target,100);
          System.out.println("setPolicy(100)="+ok);
          if(!Boolean.TRUE.equals(ok))code=4;
        }else if(action.equals("disconnect")){
          System.out.println("disconnect="+call(hf,"disconnect",sig,target));
        }else if(action.equals("disable")){
          System.out.println("setPolicy(0)="+call(hf,"setConnectionPolicy",new Class<?>[]{device,int.class},target,0));
        }
        if(!action.equals("status"))for(int i=0;i<15;i++){
          Thread.sleep(1000);
          int s=(Integer)call(hf,"getConnectionState",sig,target);
          System.out.println("t="+(i+1)+"s state="+state(s));
          if((action.equals("connect")&&s==2)||(!action.equals("connect")&&s==0))break;
        }
        int end=(Integer)call(hf,"getConnectionState",sig,target);
        System.out.println("final policy="+call(hf,"getConnectionPolicy",sig,target)+" state="+state(end));
        if(action.equals("connect")&&end!=2)code=4;
      }catch(Throwable e){e.printStackTrace();code=5;}
      finally{
        if(hf!=null)try{call(activeAdapter,"closeProfileProxy",new Class<?>[]{int.class,profile},PROFILE,hf);}catch(Exception ignored){}
        System.exit(code);
      }
    },"hfp-probe");worker.start();stat(looper,"loop",NONE);
  }
}

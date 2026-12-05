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
  static final String HFP_COMPONENT="com.android.bluetooth/com.android.bluetooth.hfpclient.HfpClientConnectionService";
  static String describeHandle(Object h)throws Exception{
    if(h==null)return "none";
    Object component=call(h,"getComponentName",NONE);
    String id=(String)call(h,"getId",NONE);
    String label=(String)call(component,"flattenToString",NONE);
    // Mask device addresses and unrelated account identifiers in output.
    return label+" idSuffix="+(id==null?"none":id.length()>5?id.substring(id.length()-5):"***");
  }
  static int account(Object ctx,Object target,boolean select)throws Exception{
    String address=(String)call(target,"getAddress",NONE);
    if(address==null || !address.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}") ||
        address.equals("02:00:00:00:00:00") || address.equals("00:00:00:00:00:00"))
      throw new IllegalStateException("Invalid or masked Bluetooth address");
    Class<?> handleClass=cls("android.telecom.PhoneAccountHandle");
    Class<?> componentClass=cls("android.content.ComponentName");
    Object component=stat(componentClass,"unflattenFromString",new Class<?>[]{String.class},HFP_COMPONENT);
    Object handle=handleClass.getConstructor(componentClass,String.class).newInstance(component,address);
    Object tm=call(ctx,"getSystemService",new Class<?>[]{String.class},"telecom");
    if(tm==null)throw new IllegalStateException("Telecom service unavailable");
    System.out.println("candidate="+describeHandle(handle));
    boolean registered=false;
    try{
      List<?> handles=(List<?>)call(tm,"getAllPhoneAccountHandles",NONE);
      for(Object h:handles)if(handle.equals(h))registered=true;
      System.out.println("candidateInAllHandles="+registered);
    }catch(Exception e){System.out.println("allHandles unavailable: "+e);}
    try{
      Object pa=call(tm,"getPhoneAccount",new Class<?>[]{handleClass},handle);
      if(pa!=null){
        registered=true;
        System.out.println("account registered=true enabled="+call(pa,"isEnabled",NONE));
      }else System.out.println("account lookup returned null");
    }catch(Exception e){System.out.println("account lookup unavailable: "+e);}
    try{
      List<?> capable=(List<?>)call(tm,"getCallCapablePhoneAccounts",NONE);
      boolean listed=capable!=null&&capable.contains(handle);
      registered|=listed;
      System.out.println("candidateCallCapable="+listed);
    }catch(Exception e){System.out.println("callCapable unavailable: "+e);}
    try{System.out.println("selectedBefore="+describeHandle(call(tm,"getUserSelectedOutgoingPhoneAccount",NONE)));}catch(Exception e){System.out.println("selectedBefore unavailable: "+e);}
    if(!select)return 0;
    if(!registered){
      System.err.println("Cannot verify account through Telecom API; no selection changed.");
      System.out.println("Local command (do not share device address): cmd telecom set-user-selected-outgoing-phone-account "+HFP_COMPONENT+" "+address+" 0");
      return 4;
    }
    call(tm,"setUserSelectedOutgoingPhoneAccount",new Class<?>[]{handleClass},handle);
    Thread.sleep(500);
    Object actual=call(tm,"getUserSelectedOutgoingPhoneAccount",NONE);
    System.out.println("selectedAfter="+describeHandle(actual));
    boolean verified=handle.equals(actual);
    System.out.println("selectionVerified="+verified);
    try{Object effective=call(tm,"getDefaultOutgoingPhoneAccount",new Class<?>[]{String.class},"tel");
      System.out.println("effectiveTel="+describeHandle(effective)+" matchesHfp="+handle.equals(effective));
    }catch(Exception e){System.out.println("effectiveTel unavailable: "+e);}
    return verified?0:4;
  }
  public static void main(String[] args) {
    try { run(args); } catch(Throwable e){e.printStackTrace(); System.exit(5);}
  }
  static void run(String[] args) throws Exception {
    String action=args.length==0?"status":args[0];
    if((action.equals("dial") ? args.length!=2 : args.length>1) || !Arrays.asList("status","connect","disconnect","disable","account","select","calls","dial","answer","reject").contains(action)){
      System.err.println("Usage: HfpProbe [status|connect|disconnect|disable|account|select|calls|answer|reject|dial NUMBER]"); System.exit(2);
    }
    if(action.equals("dial") && !args[1].matches("\\+?[0-9]{7,15}")){
      System.err.println("Use an ordinary telephone number with 7-15 digits, optionally prefixed by +. No service or short codes.");System.exit(2);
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
    System.out.println("HFP Probe 0.6 | uid="+uid+" package="+call(ctx,"getPackageName",NONE)+" opPackage="+call(ctx,"getOpPackageName",NONE));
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
    final Object shellContext=ctx;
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
        if(action.equals("account") || action.equals("select")){
          if(before!=2)throw new IllegalStateException("HFP not connected");
          code=account(shellContext,target,action.equals("select"));
          return;
        }
        if(action.equals("dial") || action.equals("answer") || action.equals("reject")){
          if(before!=2)throw new IllegalStateException("HFP not connected");
          List<?> existing=(List<?>)call(hf,"getCurrentCalls",sig,target);
          if(existing==null)throw new IllegalStateException("Call state unavailable; no action taken");
          if(action.equals("dial")){
            if(!existing.isEmpty())throw new IllegalStateException("Existing call; no new call placed");
            Object result=call(hf,"dial",new Class<?>[]{device,String.class},target,args[1]);
            System.out.println("dialRequestAccepted="+(result!=null && !Boolean.FALSE.equals(result)));
            if(result==null || Boolean.FALSE.equals(result)){code=4;return;}
          }else{
            // Only a single ringing call is eligible; do not affect active or waiting calls.
            if(existing.size()!=1 || !Integer.valueOf(4).equals(call(existing.get(0),"getState",NONE)))
              throw new IllegalStateException("Expected one incoming call; no action taken");
            Object result=action.equals("answer")?
              call(hf,"acceptCall",new Class<?>[]{device,int.class},target,0):
              call(hf,"rejectCall",sig,target);
            System.out.println(action+"RequestAccepted="+result);
            if(!Boolean.TRUE.equals(result)){code=4;return;}
          }
          // Observe asynchronous result without retrying or logging any numbers.
          for(int i=0;i<8;i++){
            Thread.sleep(1000);
            List<?> current=(List<?>)call(hf,"getCurrentCalls",sig,target);
            ArrayList<String> states=new ArrayList<>();
            if(current!=null)for(Object c:current)states.add(String.valueOf(call(c,"getState",NONE)));
            System.out.println("t="+(i+1)+"s callStates="+(current==null?"unavailable":states)+" audioState="+call(hf,"getAudioState",sig,target));
          }
          return;
        }
        if(action.equals("calls")){
          if(before!=2)throw new IllegalStateException("HFP not connected");
          List<?> calls=(List<?>)call(hf,"getCurrentCalls",sig,target);
          System.out.println("calls count="+(calls==null?"unavailable":calls.size()));
          if(calls!=null)for(Object c:calls){
            System.out.println("call id="+call(c,"getId",NONE)+" state="+call(c,"getState",NONE));
          }
          System.out.println("audioState="+call(hf,"getAudioState",sig,target));
          return;
        }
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

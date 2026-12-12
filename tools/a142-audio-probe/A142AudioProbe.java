import java.lang.reflect.*;
import java.io.*;
import java.nio.channels.*;
import java.util.*;

/** A142 only, shell only, bounded single-key experiments; no recording, calls, root or persistent settings. */
public final class A142AudioProbe {
  static final String[] KEYS={"Set_BGS_UL_Mute","Set_BGS_DL_Mute","Set_SpeechCall_UL_Mute","Set_SpeechCall_DL_Mute"};
  static final String[] NAMES={"bgs-ul","bgs-dl","speech-ul","speech-dl"};
  static final String[] TARGETS={"0","1","1","1"};
  static final Class<?>[] NONE=new Class<?>[0];
  static final File DIR=new File("/data/local/tmp");
  static final File JOURNAL=new File(DIR,"a142-audio-probe.pending");
  static Object am;
  static Class<?> audio;
  static boolean armed=false;
  static String key,baseline,target;
  static Object invoke(Object o,String n,Class<?>[] sig,Object... args)throws Exception{
    Method m=o.getClass().getMethod(n,sig);m.setAccessible(true);return m.invoke(o,args);
  }
  static Object stat(Class<?> c,String n,Class<?>[] sig,Object... args)throws Exception{
    Method m=c.getMethod(n,sig);m.setAccessible(true);return m.invoke(null,args);
  }
  static String parse(String raw,String key){
    if(raw==null)return null;
    String result=null;
    for(String p:raw.split(";")){
      String s=p.trim();
      if(s.equals(key+"=0")||s.equals(key+"=1")){
        String v=s.substring(s.length()-1);
        if(result!=null&&!result.equals(v))return null;
        result=v;
      }
    }
    return result;
  }
  static String read(String k)throws Exception{
    String raw=(String)stat(audio,"getParameters",new Class<?>[]{String.class},k);
    return parse(raw,k);
  }
  static int write(String k,String v)throws Exception{
    return (Integer)stat(audio,"setParameters",new Class<?>[]{String.class},k+"="+v);
  }
  static int mode()throws Exception{return (Integer)invoke(am,"getMode",NONE);}
  static void init()throws Exception{
    int uid=(Integer)stat(Class.forName("android.os.Process"),"myUid",NONE);
    if(uid!=2000)throw new IllegalStateException("Requires shell UID 2000.");
    Class<?> b=Class.forName("android.os.Build");
    String model=(String)b.getField("MODEL").get(null);
    String maker=(String)b.getField("MANUFACTURER").get(null);
    if(!"A142".equalsIgnoreCase(model)||!"Nothing".equalsIgnoreCase(maker))
      throw new IllegalStateException("Only Nothing A142 supported; got "+maker+" "+model);
    Class<?> l=Class.forName("android.os.Looper");
    if(stat(l,"myLooper",NONE)==null)stat(l,"prepareMainLooper",NONE);
    Object thread=stat(Class.forName("android.app.ActivityThread"),"systemMain",NONE);
    Object sys=invoke(thread,"getSystemContext",NONE);
    Object shell=invoke(sys,"createPackageContext",new Class<?>[]{String.class,int.class},"com.android.shell",0);
    Object ai=invoke(shell,"getApplicationInfo",NONE);
    int packageUid=ai.getClass().getField("uid").getInt(ai);
    if(packageUid!=uid)throw new IllegalStateException("Shell package UID mismatch: "+packageUid);
    Object ctx=shell;
    if(!"com.android.shell".equals(invoke(shell,"getOpPackageName",NONE))){
      Class<?> impl=Class.forName("android.app.ContextImpl");
      Field f=impl.getDeclaredField("mPackageInfo");
      f.setAccessible(true);
      Object loaded=f.get(shell);
      Method create;
      try{
        create=impl.getDeclaredMethod("createAppContext",Class.forName("android.app.ActivityThread"),Class.forName("android.app.LoadedApk"),String.class);
        create.setAccessible(true);
        ctx=create.invoke(null,thread,loaded,"com.android.shell");
      }catch(NoSuchMethodException e){
        create=impl.getDeclaredMethod("createAppContext",Class.forName("android.app.ActivityThread"),Class.forName("android.app.LoadedApk"));
        create.setAccessible(true);
        ctx=create.invoke(null,thread,loaded);
      }
    }
    Object attribution=invoke(ctx,"getAttributionSource",NONE);
    System.out.println("attribution uid="+invoke(attribution,"getUid",NONE)+" package="+invoke(attribution,"getPackageName",NONE));
    if(!"com.android.shell".equals(invoke(ctx,"getOpPackageName",NONE)) ||
       !"com.android.shell".equals(invoke(attribution,"getPackageName",NONE)) ||
       !Integer.valueOf(uid).equals(invoke(attribution,"getUid",NONE)))
      throw new IllegalStateException("Shell context attribution mismatch; no audio changes made.");
    Constructor<?> ctor=Class.forName("android.media.AudioManager").getDeclaredConstructor(Class.forName("android.content.Context"));
    ctor.setAccessible(true);
    am=ctor.newInstance(ctx);
    if(am==null)throw new IllegalStateException("Audio manager unavailable.");
    audio=Class.forName("android.media.AudioSystem");
    System.out.println("A142 Audio Probe 0.2 | uid="+uid+" | mode="+mode());
  }
  static void save()throws Exception{
    if(JOURNAL.exists())throw new IllegalStateException("Pending restoration; run recover first.");
    try(FileOutputStream f=new FileOutputStream(JOURNAL)){
      f.write((key+"\n"+baseline+"\n"+target+"\n").getBytes("US-ASCII")); f.getFD().sync();
    }
    armed=true;
  }
  static synchronized boolean restore(){
    if(!armed)return true;
    try{
      String now=read(key);
      if(!baseline.equals(now)){
        int rc=write(key,baseline);
        if(rc!=0)throw new IllegalStateException("restore rc="+rc);
      }
      String after=read(key);
      System.out.println("RESTORE "+key+"="+baseline+" readback="+after);
      if(!baseline.equals(after))throw new IllegalStateException("restoration not verified");
      if(!JOURNAL.delete())throw new IllegalStateException("journal not removed");
      armed=false;
      return true;
    }catch(Throwable e){
      System.err.println("RESTORE NOT VERIFIED: "+e+"; journal retained. Run recover.");
      return false;
    }
  }
  static void load()throws Exception{
    try(BufferedReader r=new BufferedReader(new FileReader(JOURNAL))){
      key=r.readLine(); baseline=r.readLine();target=r.readLine();
      int i=Arrays.asList(KEYS).indexOf(key);
      if(i<0||!("0".equals(baseline)||"1".equals(baseline))||
         !TARGETS[i].equals(target)||baseline.equals(target)||r.readLine()!=null)
        throw new IllegalStateException("Invalid journal; no writes.");
      armed=true;
    }
  }
  static int run(String[] args)throws Exception{
    if(args.length==1&&args[0].equals("selftest")){
      if(!"0".equals(parse("Set_BGS_UL_Mute=0",KEYS[0]))||
         !"1".equals(parse("foo=0;Set_BGS_UL_Mute=1;",KEYS[0]))||
         parse("0",KEYS[0])!=null||parse("",KEYS[0])!=null||
         parse("Set_BGS_UL_Mute=0;Set_BGS_UL_Mute=1",KEYS[0])!=null||
         parse("Other=1",KEYS[0])!=null)throw new AssertionError("parser");
      System.out.println("Parser self-test passed");return 0;
    }
    String action=args.length==0?"status":args[0];
    if(!((action.equals("status")&&args.length<=1)||(action.equals("recover")&&args.length==2&&args[1].equals("RESTORE"))||
      (action.equals("test")&&args.length==3&&args[2].equals("TEST")&&Arrays.asList(NAMES).contains(args[1])))){
      System.err.println("Usage: status | test bgs-ul|bgs-dl|speech-ul|speech-dl TEST | recover RESTORE");return 2;
    }
    init();
    if(action.equals("status")){
      System.out.println("pendingRestore="+JOURNAL.exists());
      for(String k:KEYS)try{System.out.println(k+"="+Optional.ofNullable(read(k)).orElse("UNKNOWN (no explicit readback)"));}
        catch(Exception e){System.out.println(k+"=UNAVAILABLE ("+e.getClass().getSimpleName()+")");}
      System.out.println("Read-only status. No recording or audio changes.");return 0;
    }
    try(RandomAccessFile f=new RandomAccessFile(new File(DIR,"a142-audio-probe.lock"),"rw");
        FileChannel c=f.getChannel();FileLock lock=c.tryLock()){
      if(lock==null)throw new IllegalStateException("Probe already running.");
      if(action.equals("recover")){
        if(!JOURNAL.exists()){System.out.println("No pending restoration.");return 0;}
        load();return restore()?0:4;
      }
      if(JOURNAL.exists())throw new IllegalStateException("Pending restoration; run recover first.");
      if(mode()!=2)throw new IllegalStateException("Requires an active cellular call in MODE_IN_CALL (2).");
      int i=Arrays.asList(NAMES).indexOf(args[1]);key=KEYS[i];target=TARGETS[i];baseline=read(key);
      if(baseline==null){System.err.println("No explicit baseline readback: refusing to write "+key);return 3;}
      if(baseline.equals(target)){System.out.println("Already at target; nothing changed.");return 0;}
      save();
      Thread hook=new Thread(()->restore(),"restore-audio-key");
      Runtime.getRuntime().addShutdownHook(hook);
      boolean ok=false,restored=false;
      try{
        System.out.println("TEST "+key+" "+baseline+" -> "+target+"; max 10 seconds. Observe both call directions.");
        int rc=write(key,target);
        String after=read(key);
        System.out.println("write rc="+rc+" readback="+after);
        if(rc==0&&target.equals(after)){
          ok=true;
          for(int n=1;n<=10;n++){
            Thread.sleep(1000);
            if(mode()!=2){System.out.println("Call mode changed; ending test.");break;}
            System.out.println("t="+n+"s");
          }
        }else System.err.println("Change not verified; restoring immediately.");
      }finally{
        restored=restore();
        Runtime.getRuntime().removeShutdownHook(hook);
      }
      return ok&&restored?0:4;
    }
  }
  public static void main(String[] args){
    int code=5;
    try{code=run(args);}catch(Throwable e){System.err.println("Probe error: "+e);if(armed)restore();}
    System.exit(code);
  }
}

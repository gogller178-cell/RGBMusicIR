package com.rgbmusic.ir;
import android.app.*;import android.os.*;import android.content.*;import android.content.pm.PackageManager;import android.hardware.ConsumerIrManager;import android.media.*;import android.widget.*;import android.view.*;
public class MainActivity extends Activity {
 ConsumerIrManager ir;
 volatile int frequency=38000;
 volatile boolean lsb=true;
 volatile int address=0;
 boolean scanning=false;
 int scanIndex=0;
 Handler scanHandler=new Handler(Looper.getMainLooper());
 int[] frequencies={38000,36000,40000};
 void scanNext(){
   if(!scanning)return;
   if(scanIndex>=12){
     scanning=false;
     status.setText("Перебор завершён");
     return;
   }
   int n=scanIndex++;
   frequency=frequencies[n/4];
   address=(n%4>=2)?255:0;
   lsb=(n%2==0);
   send(0x02);
   send(0x20);
   status.setText("Профиль "+scanIndex+"/12: "+frequency+" Hz, "+(lsb?"LSB":"MSB")+", addr="+address);
   scanHandler.postDelayed(()->scanNext(),2500);
 }
 void saveProfile(){
   scanning=false;
   scanHandler.removeCallbacksAndMessages(null);
   getPreferences(0).edit().putInt("freq",frequency)
     .putBoolean("lsb",lsb).putInt("addr",address).apply();
   status.setText("Профиль сохранён: "+frequency+" Hz, "+(lsb?"LSB":"MSB"));
 }
 volatile boolean running; Thread worker; volatile int sensitivity=65, interval=350; TextView status; final int[] colors={0x20,0xA0,0x60,0x10,0x90,0x50,0x30,0xB0,0x70,0x08,0x88,0x48};
 synchronized void send(int command){ if(ir==null||!ir.hasIrEmitter())return; int[] bytes={address,address^255,command,command^255}; int[] p=new int[67];p[0]=9000;p[1]=4500;int k=2;for(int b:bytes)for(int j=0;j<8;j++){p[k++]=560;p[k++]=((b>>(lsb?j:7-j))&1)==1?1690:560;}p[k]=560;try{ir.transmit(frequency,p);}catch(RuntimeException e){runOnUiThread(()->status.setText("Ошибка ИК: "+e.getMessage()));}}
 void button(LinearLayout l,String s,Runnable r){Button b=new Button(this);b.setText(s);b.setOnClickListener(v->r.run());l.addView(b);}
 void slider(LinearLayout l,String name,int max,int value,java.util.function.IntConsumer f){TextView t=new TextView(this);t.setText(name+": "+value);l.addView(t);SeekBar b=new SeekBar(this);b.setMax(max);b.setProgress(value);l.addView(b);b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int v,boolean u){f.accept(v);t.setText(name+": "+v);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});}
 public void onCreate(Bundle b){super.onCreate(b);ir=(ConsumerIrManager)getSystemService(CONSUMER_IR_SERVICE);ScrollView sc=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,24,24,24);sc.addView(l);setContentView(sc);
    sc.setOnApplyWindowInsetsListener((v,insets)->{
      android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars());
      v.setPadding(a.left,a.top,a.right,a.bottom);
      return insets;
    });
    if(Build.VERSION.SDK_INT>=30)sc.requestApplyInsets();
    frequency=getPreferences(0).getInt("freq",38000);
    lsb=getPreferences(0).getBoolean("lsb",true);
    address=getPreferences(0).getInt("addr",0);
status=new TextView(this);status.setText(ir!=null&&ir.hasIrEmitter()?"ИК найден. Проверьте кнопки пульта.":"ИК-передатчик недоступен");l.addView(status);
    button(l,"ПОДБОР ИК-ПРОФИЛЯ",()->{
      stop();
      scanHandler.removeCallbacksAndMessages(null);
      scanning=true;
      scanIndex=0;
      scanNext();
    });
    button(l,"ЛЕНТА СРАБОТАЛА — СОХРАНИТЬ",()->saveProfile());
    button(l,"СМЕНИТЬ ПОРЯДОК БИТОВ",()->{
      lsb=!lsb;
      saveProfile();
    });
    button(l,"СМЕНИТЬ ЧАСТОТУ",()->{
      frequency=frequency==38000?36000:frequency==36000?40000:38000;
      saveProfile();
    });
button(l,"ВКЛ",()->send(0x02));button(l,"ВЫКЛ",()->{stop();send(0x82);});button(l,"Красный",()->send(0x20));button(l,"Зелёный",()->send(0xA0));button(l,"Синий",()->send(0x60));button(l,"Белый",()->send(0xE0));slider(l,"Чувствительность",100,65,v->sensitivity=v);slider(l,"Интервал (мс, плюс 150)",850,200,v->interval=v+150);button(l,"Запустить светомузыку",()->{if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1);else start();});button(l,"Остановить",()->stop());}
 public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==1&&g.length>0&&g[0]==0)start();}
 void start(){if(running||worker!=null&&worker.isAlive())return;if(ir==null||!ir.hasIrEmitter()){status.setText("Нет доступного ИК");return;}running=true;status.setText("Слушаю музыку — направьте телефон на контроллер");worker=new Thread(()->{AudioRecord a=null;try{int n=AudioRecord.getMinBufferSize(16000,16,2);a=new AudioRecord(MediaRecorder.AudioSource.MIC,16000,16,2,Math.max(n,4096));a.startRecording();short[] buf=new short[640];double avg=100,low=0;long last=0;int c=0;while(running){int count=a.read(buf,0,buf.length);if(count<=0)break;double sum=0;for(int i=0;i<count;i++){low+=0.045*(buf[i]-low);sum+=low*low;}double rms=Math.sqrt(sum/count);double threshold=Math.max(35,avg*(2.5-sensitivity*0.018));long now=SystemClock.elapsedRealtime();if(rms>threshold&&now-last>=interval){send(colors[c++%colors.length]);last=now;}avg=avg*.94+rms*.06;}}catch(Exception e){runOnUiThread(()->status.setText("Ошибка микрофона: "+e.getMessage()));}finally{if(a!=null){try{a.stop();}catch(Exception ignored){}a.release();}running=false;}});worker.start();}
 void stop(){running=false;if(status!=null)status.setText("Остановлено");} protected void onPause(){super.onPause();scanning=false;scanHandler.removeCallbacksAndMessages(null);stop();}
}

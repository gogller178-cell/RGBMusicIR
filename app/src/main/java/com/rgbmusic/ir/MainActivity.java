package com.rgbmusic.ir;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.ConsumerIrManager;
import android.media.*;
import android.widget.*;
import android.view.*;

public class MainActivity extends Activity {

    ConsumerIrManager ir;
    TextView status;
    TextView info;

    volatile int profile = 0;
    volatile int frequency = 38000;
    volatile boolean msb = true;
    volatile int repeats = 2;
    volatile boolean running = false;
    volatile int sensitivity = 65;
    volatile int interval = 350;

    Thread worker;
    boolean scanning = false;
    int scanIndex = 0;

    Handler handler = new Handler(Looper.getMainLooper());

    final int[] addresses = {0xF7, 0xFF, 0xEF};
    final int[] frequencies = {38000, 36000, 40000};

    final int[][] codes = {
        {
            0x00,0x80,0x40,0xC0,
            0x20,0xA0,0x60,0xE0,
            0x10,0x90,0x50,0xD0,
            0x30,0xB0,0x70,0xF0,
            0x08,0x88,0x48,0xC8,
            0x28,0xA8,0x68,0xE8
        },
        {
            0xA0,0x20,0xF8,0xB0,
            0x98,0xD8,0x88,0xA8,
            0xE8,0x48,0x68,0xB8,
            0x02,0x32,0x78,0x00,
            0x50,0x28,0xF0,0x58,
            0x38,0x08,0x30,0xD0
        },
        {
            0x00,0x01,0x02,0x03,
            0x04,0x05,0x06,0x07,
            0x08,0x09,0x0A,0x0B,
            0x0C,0x0D,0x0E,0x0F,
            0x10,0x11,0x12,0x13,
            0x14,0x15,0x16,0x17
        }
    };

    final String[] names = {
        "+ Ярк","- Ярк","OFF","ON",
        "R","G","B","W",
        "R1","G1","B1","FLASH",
        "R2","G2","B2","STROBE",
        "R3","G3","B3","FADE",
        "R4","G4","B4","SMOOTH"
    };

    final int[] musicColors = {
        4,5,6,8,9,10,12,13,14,16,17,18,20,21,22
    };

    void updateInfo() {
        info.setText(String.format(
            "Профиль: 00%02X | %d Гц | %s | Повторы: %d",
            addresses[profile], frequency,
            msb ? "MSB" : "LSB", repeats
        ));
    }

    synchronized void send(int key) {
        if(ir == null || !ir.hasIrEmitter()) return;

        int selected = profile;
        int command = codes[selected][key];
        int freq = frequency;
        boolean order = msb;
        int count = repeats;

        int[] bytes = {
            0, addresses[selected],
            command, command ^ 255
        };

        int[] pattern = new int[67];
        pattern[0] = 9000;
        pattern[1] = 4500;

        int k = 2;

        for(int b : bytes) {
            for(int j = 0; j < 8; j++) {
                pattern[k++] = 560;
                pattern[k++] =
                    ((b >> (order ? 7-j : j)) & 1)
                    == 1 ? 1690 : 560;
            }
        }

        pattern[k] = 560;

        try {
            for(int i = 0; i < count; i++) {
                ir.transmit(freq, pattern);
                if(i+1 < count)
                    SystemClock.sleep(45);
            }
        } catch(Exception e) {
            runOnUiThread(() ->
                status.setText("Ошибка ИК: " + e.getMessage())
            );
        }
    }

    void stopScan() {
        scanning = false;
        handler.removeCallbacksAndMessages(null);
    }

    void scanNext() {
        if(!scanning) return;

        if(scanIndex >= 36) {
            stopScan();
            status.setText("Все 36 вариантов проверены");
            return;
        }

        int n = scanIndex++;

        profile = n % 3;
        frequency = frequencies[(n / 3) % 3];
        msb = ((n / 9) % 2 == 0);
        repeats = n < 18 ? 1 : 2;

        updateInfo();

        status.setText("Проверка " + scanIndex + "/36");

        send(3);

        handler.postDelayed(() -> {
            if(scanning) send(4);
        }, 350);

        handler.postDelayed(() -> {
            if(scanning) send(6);
        }, 850);

        handler.postDelayed(this::scanNext, 3500);
    }

    void saveProfile() {
        stopScan();getPreferences(0).edit()
            .putInt("profile2", profile)
            .putInt("frequency2", frequency)
            .putBoolean("msb2", msb)
            .putInt("repeats2", repeats)
            .apply();

        updateInfo();
        status.setText("Рабочий профиль сохранён");
    }

    void button(LinearLayout l, String name, Runnable r) {
        Button b = new Button(this);
        b.setText(name);
        b.setOnClickListener(v -> r.run());
        l.addView(b);
    }

    void slider(LinearLayout l, String name,
                int max, int value,
                java.util.function.IntConsumer f) {

        TextView t = new TextView(this);
        t.setTextColor(0xFFDDDDEE);
        t.setText(name + ": " + value);
        l.addView(t);

        SeekBar s = new SeekBar(this);
        s.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF9575FF)); s.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFB39DFF)); s.setMax(max);
        s.setProgress(value);
        l.addView(s);

        s.setOnSeekBarChangeListener(
            new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(
                    SeekBar b, int v, boolean user) {
                    f.accept(v);
                    t.setText(name + ": " + v);
                }
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){}
            }
        );
    }


    final int BG=0xFF101119, PANEL=0xFF1C1E29, ACCENT=0xFF7354DC, TEXT=0xFFF5F5FA, MUTED=0xFFAAAABB;
    volatile float audioLevel=0;
    boolean powerOn=true;
    int selectedColor=0xFF8B5CF6;
    View preview,wave;
    TextView powerLabel;
    LinearLayout settingsPanel;
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    android.graphics.drawable.GradientDrawable shape(int color,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    TextView label(String text,int size,int color){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(6),0,dp(6));return t;}
    void heading(LinearLayout l,String text){TextView t=label(text,17,TEXT);t.setTypeface(null,1);t.setPadding(0,dp(16),0,dp(8));l.addView(t);}
    LinearLayout panel(LinearLayout parent){LinearLayout l=column();l.setBackground(shape(PANEL,20));l.setPadding(dp(16),dp(12),dp(16),dp(12));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,dp(8));parent.addView(l,lp);return l;}
    TextView tile(LinearLayout parent,String text,int bg,int fg,int height,boolean weighted,Runnable action){TextView t=label(text,15,fg);t.setGravity(Gravity.CENTER);t.setTypeface(null,1);t.setBackground(shape(bg,14));t.setClickable(true);t.setFocusable(true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(weighted?0:-1,dp(height),weighted?1f:0f);lp.setMargins(dp(3),dp(4),dp(3),dp(4));parent.addView(t,lp);t.setOnClickListener(v->action.run());return t;}
    // RGB31_MARKER
    final Handler fxHandler = new Handler(Looper.getMainLooper());
    int fxSpeed=600, fxIndex=0, fxMode=-1;
    volatile int musicMode=0;
    final java.util.Random random=new java.util.Random();
    final String[] fxNames={"Радуга","Красный / синий","Камин","Океан","Северное сияние","Дискотека","Белые вспышки","Новогодний"};
    final int[][] fxKeys={{4,8,16,20,5,13,6,18},{4,6},{4,8,12,16,20},{6,13,17,9},{5,13,18,14},{4,5,6,8,9,10,12,13,14,16,17,18,20,21,22},{7,2,3,7},{4,5,7}};
    void fxTick(){
        if(fxMode<0)return;
        int[] seq=fxKeys[fxMode];
        int key=seq[(fxMode==2||fxMode==5)?random.nextInt(seq.length):fxIndex++%seq.length];
        send(key);
        fxHandler.postDelayed(this::fxTick,Math.max(500,fxSpeed));
    }
    void startFx(int mode){stop();if(!beginBackground(false))return;fxMode=mode;fxIndex=0;send(3);status.setText("Эффект: "+fxNames[mode]);fxHandler.postDelayed(this::fxTick,250);}
    void addFx(LinearLayout root){
        LinearLayout p=panel(root);heading(p,"Программные эффекты");
        for(int i=0;i<fxNames.length;i+=2){LinearLayout r=row();p.addView(r);for(int j=i;j<i+2;j++){final int mode=j;tile(r,fxNames[j],0xFF343644,TEXT,56,true,()->startFx(mode));}}
        slider(p,"Пауза эффекта + 500 мс",1500,100,v->fxSpeed=v+500);
        tile(p,"Остановить эффект",ACCENT,TEXT,48,false,this::stop);
        p.addView(label("Вспышки могут вызывать дискомфорт. Не используйте при фоточувствительности.",12,MUTED));
    }
    int brightCode(int key){return getPreferences(0).getInt("bright31_"+profile+"_"+key,codes[profile][key]);}
    int brightStyle(){return getPreferences(0).getInt("bright31_style",0);}
    synchronized void brightness(int key){
        if(ir==null||!ir.hasIrEmitter())return;
        int cmd=brightCode(key);int[] bytes={0,addresses[profile],cmd,cmd^255};int[] p=new int[67];p[0]=9000;p[1]=4500;int k=2;
        for(int b:bytes)for(int j=0;j<8;j++){p[k++]=560;p[k++]=((b>>(msb?7-j:j))&1)==1?1690:560;}p[k]=560;
        try{ir.transmit(frequency,p);if(brightStyle()==1){SystemClock.sleep(40);ir.transmit(frequency,new int[]{9000,2250,560});}else if(brightStyle()==2){SystemClock.sleep(45);ir.transmit(frequency,p);}}catch(Exception e){status.setText("Ошибка ИК: "+e.getMessage());}
    }
    void bindBright(TextView v,int key){
        v.setOnTouchListener(new View.OnTouchListener(){boolean held=false;final Runnable repeat=new Runnable(){public void run(){if(held){brightness(key);fxHandler.postDelayed(this,250);}}};public boolean onTouch(View view,android.view.MotionEvent e){switch(e.getActionMasked()){case 0:stop();held=true;brightness(key);fxHandler.postDelayed(repeat,450);return true;case 1:case 3:held=false;fxHandler.removeCallbacks(repeat);return true;}return true;}});
    }
    void brightSetup(){
        stop();LinearLayout l=column();l.setPadding(dp(20),dp(8),dp(20),dp(8));
        EditText plus=new EditText(this),minus=new EditText(this);plus.setSingleLine();minus.setSingleLine();plus.setText(String.format("%02X",brightCode(0)));minus.setText(String.format("%02X",brightCode(1)));l.addView(label("Код + (HEX)",15,TEXT));l.addView(plus);l.addView(label("Код − (HEX)",15,TEXT));l.addView(minus);
        Spinner mode=new Spinner(this);mode.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Один кадр","NEC repeat","Два кадра"}));mode.setSelection(brightStyle());l.addView(mode);
        Runnable save=()->{try{int a=Integer.parseInt(plus.getText().toString().trim(),16),b=Integer.parseInt(minus.getText().toString().trim(),16);if(a<0||a>255||b<0||b>255)throw new IllegalArgumentException();getPreferences(0).edit().putInt("bright31_"+profile+"_0",a).putInt("bright31_"+profile+"_1",b).putInt("bright31_style",mode.getSelectedItemPosition()).apply();status.setText("Коды яркости сохранены");}catch(Exception e){status.setText("Введите HEX от 00 до FF");}};
        tile(l,"Сохранить и проверить +",ACCENT,TEXT,48,false,()->{save.run();brightness(0);});tile(l,"Сохранить и проверить −",ACCENT,TEXT,48,false,()->{save.run();brightness(1);});
        new AlertDialog.Builder(this,android.R.style.Theme_Material_Dialog_Alert).setTitle("Диагностика яркости").setView(l).setPositiveButton("Готово",(d,w)->save.run()).show();
    }
    void remote(int key){stop();send(key);}
    void refreshPreview(){preview.invalidate();powerLabel.setText(powerOn?"Освещение включено":"Освещение выключено");}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(0);
        ir=(ConsumerIrManager)getSystemService(CONSUMER_IR_SERVICE);
        profile=getPreferences(0).getInt("profile2",0);frequency=getPreferences(0).getInt("frequency2",38000);msb=getPreferences(0).getBoolean("msb2",true);repeats=getPreferences(0).getInt("repeats2",2);
        ScrollView sc=new ScrollView(this);sc.setBackgroundColor(BG);sc.setFillViewport(true);sc.setVerticalScrollBarEnabled(false);LinearLayout root=column();root.setPadding(dp(16),dp(12),dp(16),dp(24));sc.addView(root);setContentView(sc);
        if(Build.VERSION.SDK_INT>=30){sc.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(a.left,a.top,a.right,a.bottom);return insets;});sc.requestApplyInsets();}
        TextView title=label("RGB Music",30,TEXT);title.setTypeface(null,1);root.addView(title);root.addView(label("SMART LED CONTROLLER / 3.2",12,MUTED));
        LinearLayout light=panel(root);
        preview=new View(this){android.graphics.Paint paint=new android.graphics.Paint(3);protected void onDraw(android.graphics.Canvas c){float w=getWidth(),y=getHeight()/2f;paint.setColor(0xFF30323D);c.drawRoundRect(dp(4),y-dp(13),w-dp(4),y+dp(13),dp(13),dp(13),paint);float step=(w-dp(20))/18f;for(int i=0;i<18;i++){float x=dp(10)+step*i;paint.setColor(powerOn?selectedColor:0xFF454550);c.drawRoundRect(x,y-dp(7),x+step*.7f,y+dp(7),dp(3),dp(3),paint);}}};
        light.addView(preview,new LinearLayout.LayoutParams(-1,dp(65)));powerLabel=label("Освещение включено",13,MUTED);powerLabel.setGravity(Gravity.CENTER);light.addView(powerLabel);
        LinearLayout powerRow=row();light.addView(powerRow);tile(powerRow,"ВКЛ",ACCENT,TEXT,48,true,()->{remote(3);powerOn=true;refreshPreview();});tile(powerRow,"ВЫКЛ",0xFF343644,TEXT,48,true,()->{remote(2);powerOn=false;refreshPreview();});
        heading(light,"Яркость");LinearLayout bright=row();light.addView(bright);bindBright(tile(bright,"−",0xFF343644,TEXT,56,true,()->brightness(1)),1);TextView sun=label("☀",28,TEXT);sun.setGravity(Gravity.CENTER);bright.addView(sun,new LinearLayout.LayoutParams(dp(65),-2));bindBright(tile(bright,"+",ACCENT,TEXT,56,true,()->brightness(0)),0);
        heading(root,"Цвет освещения");int[] palette={0xFFFF3030,0xFF21DC65,0xFF3478FF,0xFFFFFFFF,0xFFFF6530,0xFF12C99B,0xFF7045FF,0xFFFF9C20,0xFF19C8E9,0xFFA647FF,0xFFFFBB20,0xFF268CDE,0xFFDB36D8,0xFFFFDE35,0xFF333399,0xFFFFB5D5};int[] keys={4,5,6,7,8,9,10,12,13,14,16,17,18,20,21,22};
        for(int r=0;r<4;r++){LinearLayout line=row();root.addView(line);for(int j=0;j<4;j++){final int i=r*4+j;tile(line,"",palette[i],TEXT,54,true,()->{remote(keys[i]);selectedColor=palette[i];refreshPreview();});}}
        heading(root,"Световые эффекты");LinearLayout effects=row();root.addView(effects);String[] effectNames={"Flash","Strobe","Fade","Smooth"};int[] effectKeys={11,15,19,23};for(int i=0;i<4;i++){final int key=effectKeys[i];tile(effects,effectNames[i],0xFF292B39,TEXT,48,true,()->remote(key));}
        addFx(root); LinearLayout music=panel(root);heading(music,"♫ Светомузыка");wave=new View(this){android.graphics.Paint paint=new android.graphics.Paint(3);protected void onDraw(android.graphics.Canvas c){float w=getWidth(),h=getHeight(),step=w/36f;double time=SystemClock.elapsedRealtime()/110.0;for(int i=0;i<36;i++){float amplitude=running?Math.min(1f,audioLevel):0f;float bar=dp(5)+(h-dp(8))*amplitude*(float)(.25+.75*Math.abs(Math.sin(i*.73+time)));paint.setColor(running?ACCENT:0xFF454258);c.drawRoundRect(i*step+1,(h-bar)/2,i*step+step*.62f,(h+bar)/2,dp(3),dp(3),paint);}if(running)postInvalidateDelayed(40);}};
        music.addView(wave,new LinearLayout.LayoutParams(-1,dp(85)));tile(music,"Режим музыки: басы / случайный / тёплый",0xFF343644,TEXT,48,false,()->{musicMode=(musicMode+1)%3;status.setText(new String[]{"Басы — радуга","Басы — случайные цвета","Басы — тёплые цвета"}[musicMode]);});slider(music,"Чувствительность",100,65,v->sensitivity=v);slider(music,"Интервал + 150 мс",850,200,v->interval=v+150);
        tile(music,"▶ Запустить светомузыку",ACCENT,TEXT,54,false,()->{if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1);else start();wave.invalidate();});tile(music,"■ Остановить",0xFF343644,TEXT,46,false,()->{stop();wave.invalidate();});
        status=label(ir!=null&&ir.hasIrEmitter()?"ИК-передатчик готов":"ИК-передатчик недоступен",13,MUTED);music.addView(status);
        Switch keepScreen=new Switch(this);
        keepScreen.setText("Не выключать экран");keepScreen.setTextColor(TEXT);
        keepScreen.setChecked(getPreferences(0).getBoolean("keepScreen32",false));
        if(keepScreen.isChecked())getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        keepScreen.setOnCheckedChangeListener((v,on)->{
            getPreferences(0).edit().putBoolean("keepScreen32",on).apply();
            if(on)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });root.addView(keepScreen);
        tile(root,"⚙  Настройки ИК-профиля",PANEL,MUTED,48,false,()->settingsPanel.setVisibility(settingsPanel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));settingsPanel=panel(root);settingsPanel.setVisibility(View.GONE);info=label("",13,MUTED);settingsPanel.addView(info);updateInfo();tile(settingsPanel,"Диагностика яркости",ACCENT,TEXT,48,false,this::brightSetup);tile(settingsPanel,"Автоподбор — 36 вариантов",ACCENT,TEXT,48,false,()->{stop();scanIndex=0;scanning=true;scanNext();});tile(settingsPanel,"Сохранить рабочий профиль",0xFF343644,TEXT,48,false,this::saveProfile);tile(settingsPanel,"Сменить профиль",0xFF343644,TEXT,44,false,()->{stop();profile=(profile+1)%3;updateInfo();});tile(settingsPanel,"Сменить порядок битов",0xFF343644,TEXT,44,false,()->{stop();msb=!msb;updateInfo();});tile(settingsPanel,"Сменить частоту",0xFF343644,TEXT,44,false,()->{stop();frequency=frequency==38000?36000:frequency==36000?40000:38000;updateInfo();});tile(settingsPanel,"Сменить количество повторов",0xFF343644,TEXT,44,false,()->{stop();repeats=repeats%3+1;updateInfo();});TextView footer=label("RGB MUSIC IR • VERSION 3.2",11,MUTED);footer.setGravity(Gravity.CENTER);root.addView(footer);
    }
    @Override
    public void onRequestPermissionsResult(
        int r,String[] p,int[] g) {

        super.onRequestPermissionsResult(r,p,g);

        if(r == 1 && g.length > 0 && g[0] == 0)
            start();
    }

    void start() {
        stopScan();

        if(running || worker != null && worker.isAlive())
            return;

        if(ir == null || !ir.hasIrEmitter()) {
            status.setText("Нет доступного ИК");
            return;
        }

        if(!beginBackground(true))return;
        running = true;
        status.setText("Светомузыка работает"); if(wave!=null)wave.invalidate();

        worker = new Thread(() -> {
            AudioRecord a = null;

            try {
                int n = AudioRecord.getMinBufferSize(
                    16000,16,2);

                a = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    16000,16,2,Math.max(n,4096));

                a.startRecording();

                short[] buf = new short[640];

                double avg = 100;
                double low = 0;
                long last = 0;
                int c = 0;

                while(running) {
                    int count = a.read(buf,0,buf.length);
                    if(count <= 0) break;

                    double sum = 0;

                    for(int i=0;i<count;i++) {
                        low += 0.045*(buf[i]-low);
                        sum += low*low;
                    }

                    double rms = Math.sqrt(sum/count);
 audioLevel=(float)Math.min(1.0,rms/Math.max(100.0,avg*2)); if(wave!=null)wave.postInvalidate();

                    double threshold = Math.max(
                        35,avg*(2.5-sensitivity*0.018));

                    long now = SystemClock.elapsedRealtime();

                    if(rms > threshold &&
                       now-last >= interval && running) {

                        send(musicMode==1?musicColors[random.nextInt(musicColors.length)]:musicMode==2?fxKeys[2][c++%fxKeys[2].length]:musicColors[c++%musicColors.length]);

                        last = now;
                    }

                    avg = avg*.94+rms*.06;
                }

            } catch(Exception e) {
                runOnUiThread(() ->
                    status.setText(
                        "Ошибка микрофона: "+e.getMessage()));

            } finally {
                if(a != null) {
                    try { a.stop(); }
                    catch(Exception ignored){}
                    a.release();
                }
                running=false;
                runOnUiThread(()->{if(!running && fxMode<0)endBackground();});
            }
        });
        worker.start();
    }

    void stop(){endBackground();fxMode=-1;fxHandler.removeCallbacksAndMessages(null);
        running = false;
        stopScan();
        if(status != null)
            status.setText("Остановлено");
    }@Override
    protected void onPause(){
        super.onPause(); stopScan();
        if(fxMode<0)fxHandler.removeCallbacksAndMessages(null);
    }
    @Override protected void onDestroy(){stop();super.onDestroy();}
    // RGB32_MARKER
    boolean beginBackground(boolean microphone){
        try {
            PlaybackService.owner=this;
            Intent i=new Intent(this,PlaybackService.class);
            i.putExtra("microphone",microphone);
            startService(i);
            return true;
        } catch(RuntimeException e){
            PlaybackService.owner=null;
            status.setText("Ошибка фоновой службы: "+e.getMessage());
            return false;
        }
    }
    void endBackground(){
        if(PlaybackService.owner==this){
            PlaybackService.owner=null;
            stopService(new Intent(this,PlaybackService.class));
        }
    }
}

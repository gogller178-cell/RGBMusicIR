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
        t.setText(name + ": " + value);
        l.addView(t);

        SeekBar s = new SeekBar(this);
        s.setMax(max);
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

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);

        ir = (ConsumerIrManager)
            getSystemService(CONSUMER_IR_SERVICE);

        profile = getPreferences(0).getInt("profile2",0);
        frequency = getPreferences(0)
            .getInt("frequency2",38000);
        msb = getPreferences(0).getBoolean("msb2",true);
        repeats = getPreferences(0).getInt("repeats2",2);

        ScrollView sc = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);

        l.setOrientation(1);
        l.setPadding(20,20,20,20);

        sc.addView(l);
        setContentView(sc);

        if(Build.VERSION.SDK_INT >= 30) {
            sc.setOnApplyWindowInsetsListener((v,insets) -> {
                android.graphics.Insets a =
                    insets.getInsets(
                        WindowInsets.Type.systemBars());
                v.setPadding(a.left,a.top,a.right,a.bottom);
                return insets;
            });
            sc.requestApplyInsets();
        }

        TextView title = new TextView(this);
        title.setText("RGB Music IR 2.0");
        title.setTextSize(25);
        l.addView(title);

        status = new TextView(this);
        status.setText(ir != null && ir.hasIrEmitter()
            ? "ИК-передатчик найден"
            : "ИК-передатчик недоступен");
        l.addView(status);

        info = new TextView(this);
        l.addView(info);
        updateInfo();

        button(l,"АВТОПОДБОР — 36 ВАРИАНТОВ",() -> {
            stop();
            scanIndex = 0;
            scanning = true;
            scanNext();
        });

        button(l,"ЛЕНТА СРАБОТАЛА — СОХРАНИТЬ",
            this::saveProfile);

        button(l,"СМЕНИТЬ ПРОФИЛЬ",() -> {
            stop();
            profile = (profile + 1) % 3;
            updateInfo();
        });

        button(l,"СМЕНИТЬ ПОРЯДОК БИТОВ",() -> {
            stop();
            msb = !msb;
            updateInfo();
        });

        button(l,"СМЕНИТЬ ЧАСТОТУ",() -> {
            stop();
            frequency = frequency == 38000 ? 36000 :
                        frequency == 36000 ? 40000 : 38000;
            updateInfo();
        });

        button(l,"СМЕНИТЬ КОЛИЧЕСТВО ПОВТОРОВ",() -> {
            stop();
            repeats = repeats % 3 + 1;
            updateInfo();
        });

        int[] bg = {
            0xFF666666,0xFF666666,0xFF222222,0xFFAA2222,
            0xFFCC2222,0xFF228833,0xFF2244CC,0xFFEEEEEE,
            0xFFEE4422,0xFF229966,0xFF333399,0xFF555555,
            0xFFFF6622,0xFF22AAAA,0xFF663399,0xFF555555,
            0xFFFF9922,0xFF2266AA,0xFF993399,0xFF555555,
            0xFFEEDD22,0xFF333388,0xFFCC2266,0xFF555555
        };for(int row = 0; row < 6; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(0);

            for(int col = 0; col < 4; col++) {
                final int key = row * 4 + col;

                Button btn = new Button(this);
                btn.setText(names[key]);
                btn.setTextSize(12);
                btn.setPadding(0,0,0,0);
                btn.setBackgroundTintList(
                    android.content.res.ColorStateList
                        .valueOf(bg[key]));

                btn.setTextColor(
                    key == 7 || key == 20
                    ? 0xFF111111 : 0xFFFFFFFF);

                btn.setOnClickListener(v -> {
                    stop();
                    send(key);
                });

                line.addView(btn,
                    new LinearLayout.LayoutParams(
                        0,140,1f));
            }

            l.addView(line);
        }

        slider(l,"Чувствительность",100,65,
            v -> sensitivity = v);

        slider(l,"Интервал + 150 мс",850,200,
            v -> interval = v + 150);

        button(l,"ЗАПУСТИТЬ СВЕТОМУЗЫКУ",() -> {
            if(checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

                requestPermissions(new String[]{
                    android.Manifest.permission.RECORD_AUDIO
                },1);

            } else start();
        });

        button(l,"ОСТАНОВИТЬ",this::stop);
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

        running = true;
        status.setText("Светомузыка работает");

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

                    double threshold = Math.max(
                        35,avg*(2.5-sensitivity*0.018));

                    long now = SystemClock.elapsedRealtime();

                    if(rms > threshold &&
                       now-last >= interval && running) {

                        send(musicColors[
                            c++ % musicColors.length]);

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
                running = false;
            }
        });

        worker.start();
    }

    void stop() {
        running = false;
        stopScan();
        if(status != null)
            status.setText("Остановлено");
    }@Override
    protected void onPause() {
        super.onPause();
        stop();
    }
}

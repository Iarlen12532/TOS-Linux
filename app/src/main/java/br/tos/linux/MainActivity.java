package br.tos.linux;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.Settings;
import android.system.Os;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextClock;
import android.widget.TextView;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public class MainActivity extends Activity {
  private TextView status, battery, batteryCard;
  private BroadcastReceiver batRx;
  private Process linux;
  private FrameLayout root;
  private WebView web;
  private File rootfs;
  private float res = 1f;

  static abstract class Sk implements SeekBar.OnSeekBarChangeListener {
    public void onStartTrackingTouch(SeekBar s) {}
    public void onStopTrackingTouch(SeekBar s) {}
  }

  private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    startForegroundService(new Intent(this, KeepAlive.class));
    requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
    status = new TextView(this);
    status.setTextSize(18);
    status.setPadding(48, 48, 48, 48);
    setContentView(status);
    new Thread(() -> {
      try { boot(); } catch (Throwable e) { say("Erro: " + e + "\n\n" + logTail()); }
    }).start();
  }

  @Override public void onWindowFocusChanged(boolean f) {
    getWindow().getDecorView().setSystemUiVisibility(
      View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
      | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
  }

  private void say(String s) { runOnUiThread(() -> status.setText(s)); }

  private String logTail() {
    try {
      String s = new String(Files.readAllBytes(new File(getFilesDir(), "log.txt").toPath()));
      return s.length() > 1500 ? s.substring(s.length() - 1500) : s;
    } catch (Exception e) { return "(sem log)"; }
  }

  private ProcessBuilder proot(List<String> args) {
    String lib = getApplicationInfo().nativeLibraryDir;
    List<String> c = new ArrayList<>();
    c.add(lib + "/libproot.so");
    c.add("--link2symlink");
    c.addAll(args);
    ProcessBuilder p = new ProcessBuilder(c);
    p.environment().put("LD_LIBRARY_PATH", lib);
    p.environment().put("PROOT_LOADER", lib + "/libproot-loader.so");
    p.environment().put("PROOT_TMP_DIR", getCacheDir().getPath());
    p.redirectErrorStream(true);
    p.redirectOutput(new File(getFilesDir(), "log.txt"));
    return p;
  }

  private void extract(File tar, File root) throws Exception {
    int n = 0;
    byte[] buf = new byte[1 << 16];
    try (TarArchiveInputStream t = new TarArchiveInputStream(new GzipCompressorInputStream(
        new BufferedInputStream(new FileInputStream(tar), 1 << 16)))) {
      TarArchiveEntry e;
      while ((e = t.getNextTarEntry()) != null) {
        File f = new File(root, e.getName());
        int mode = e.getMode() & 07777;
        if (e.isDirectory()) {
          f.mkdirs();
          Os.chmod(f.getPath(), mode | 0700);
        } else if (e.isSymbolicLink()) {
          f.getParentFile().mkdirs();
          f.delete();
          Os.symlink(e.getLinkName(), f.getPath());
        } else if (e.isLink()) {
          f.getParentFile().mkdirs();
          f.delete();
          Files.copy(new File(root, e.getLinkName()).toPath(), f.toPath());
        } else if (e.isFile()) {
          f.getParentFile().mkdirs();
          f.delete();
          try (OutputStream o = new FileOutputStream(f)) {
            for (int r; (r = t.read(buf)) > 0; ) o.write(buf, 0, r);
          }
          Os.chmod(f.getPath(), mode | 0600);
        }
        if (++n % 1500 == 0) say("Instalando o sistema: " + n + " arquivos\n(alguns minutos, não feche)");
      }
    }
  }

  private void boot() throws Exception {
    rootfs = new File(getFilesDir(), "rootfs");
    File ok = new File(getFilesDir(), "instalado");
    if (!ok.exists()) {
      File tar = new File(getFilesDir(), "rootfs.tar.gz");
      URL url = new URL("https://github.com/" + getString(R.string.repo)
          + "/releases/download/rootfs/rootfs.tar.gz");
      HttpURLConnection h = (HttpURLConnection) url.openConnection();
      if (h.getResponseCode() != 200) throw new IOException("download " + h.getResponseCode());
      try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tar)) {
        byte[] buf = new byte[1 << 16];
        long total = 0;
        for (int n, i = 0; (n = in.read(buf)) > 0; i++) {
          out.write(buf, 0, n);
          total += n;
          if (i % 200 == 0) say("Baixando o sistema: " + total / 1000000 + " MB");
        }
      }
      say("Instalando o sistema...");
      rootfs.mkdirs();
      extract(tar, rootfs);
      tar.delete();
      ok.createNewFile();
    }
    for (int i = 0; i < 40 && checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE")
        != android.content.pm.PackageManager.PERMISSION_GRANTED; i++) {
      say("Permita o acesso aos arquivos para ver a pasta Downloads...");
      Thread.sleep(1000);
    }
    File dns = new File(rootfs, "etc/resolv.conf");
    dns.delete();
    Files.write(dns.toPath(), "nameserver 1.1.1.1\nnameserver 8.8.8.8\n".getBytes());
    new File(rootfs, "root/Downloads").mkdirs();
    new File(rootfs, "tmp").mkdirs();
    DisplayMetrics m = getResources().getDisplayMetrics();
    Files.write(new File(rootfs, "tmp/tos-dpi").toPath(),
        String.valueOf(Math.round(96 * m.density)).getBytes());
    try (InputStream in = getAssets().open("start.sh")) {
      Files.copy(in, new File(rootfs, "start.sh").toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    String senha = UUID.randomUUID().toString().substring(0, 8);
    say("Ligando o TOS...");
    linux = proot(Arrays.asList("--kill-on-exit", "--sysvipc", "-0",
        "-r", rootfs.getPath(), "-b", "/dev", "-b", "/proc", "-b", "/sys",
        "-b", rootfs.getPath() + "/tmp:/dev/shm",
        "-b", "/storage/emulated/0/Download:/root/Downloads", "-w", "/root",
        "/usr/bin/env", "-i", "HOME=/root", "USER=root", "LANG=C.UTF-8", "TERM=xterm-256color",
        "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
        "/bin/bash", "/start.sh", senha)).start();
    for (int i = 0; ; i++) {
      try (Socket s = new Socket("127.0.0.1", 6080)) { break; }
      catch (IOException e) {
        if (i > 60 || !linux.isAlive()) throw new IOException("o Linux não iniciou");
        Thread.sleep(1000);
      }
    }
    Thread.sleep(2000);
    runOnUiThread(() -> buildUi(senha));
  }

  private void setRes(float r) {
    DisplayMetrics m = getResources().getDisplayMetrics();
    int css = Math.round(Math.max(m.widthPixels, m.heightPixels) * r);
    int dpi = Math.round(96 * m.density * r);
    try { Files.write(new File(rootfs, "tmp/tos-dpi").toPath(), String.valueOf(dpi).getBytes()); }
    catch (Exception e) { }
    web.evaluateJavascript("(function(w){var m=document.querySelector('meta[name=viewport]');"
        + "if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}"
        + "m.content='width='+w+',user-scalable=no';"
        + "setTimeout(function(){window.dispatchEvent(new Event('resize'))},500);})(" + css + ")", null);
  }

  private void buildUi(String senha) {
    root = new FrameLayout(this);
    web = new WebView(this);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setUseWideViewPort(true);
    s.setLoadWithOverviewMode(true);
    web.setWebViewClient(new WebViewClient() {
      @Override public void onPageFinished(WebView v, String u) {
        setRes(res);
        v.postDelayed(() -> setRes(res), 3000);
      }
    });
    root.addView(web, new FrameLayout.LayoutParams(-1, -1));
    buildBar();
    setContentView(root);
    web.loadUrl("http://127.0.0.1:6080/vnc.html?autoconnect=1&resize=remote&password=" + senha);
    web.requestFocus();
  }

  private TextView tv(String t) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextColor(0xFF222222);
    v.setTextSize(13);
    v.setPadding(dp(8), 0, dp(8), 0);
    return v;
  }

  private void buildBar() {
    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setBackgroundColor(0xF2F5F5F5);
    battery = tv("");
    TextClock clock = new TextClock(this);
    clock.setFormat12Hour("EEE d MMM  HH:mm");
    clock.setFormat24Hour("EEE d MMM  HH:mm");
    clock.setTextColor(0xFF222222);
    clock.setTextSize(13);
    clock.setPadding(dp(8), 0, dp(8), 0);
    TextView gear = tv("⚙");
    gear.setTextSize(16);
    bar.addView(battery);
    bar.addView(clock);
    bar.addView(gear);
    root.addView(bar, new FrameLayout.LayoutParams(-2, dp(28), Gravity.TOP | Gravity.END));

    batteryCard = tv("Bateria: ...");
    batRx = new BroadcastReceiver() {
      @Override public void onReceive(Context c, Intent i) {
        int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
        int sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        boolean ch = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        int pct = l * 100 / sc;
        battery.setText((ch ? "⚡ " : "🔋 ") + pct + "%");
        batteryCard.setText("Bateria: " + pct + "%" + (ch ? " (carregando)" : ""));
      }
    };
    registerReceiver(batRx, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(16), dp(12), dp(16), dp(12));
    GradientDrawable g = new GradientDrawable();
    g.setColor(0xF5FFFFFF);
    g.setCornerRadius(dp(16));
    card.setBackground(g);
    card.setVisibility(View.GONE);

    SeekBar br = new SeekBar(this);
    br.setMax(100);
    int b0 = 180;
    try { b0 = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS); }
    catch (Exception e) { }
    br.setProgress(Math.max(5, b0 * 100 / 255));
    br.setOnSeekBarChangeListener(new Sk() {
      public void onProgressChanged(SeekBar sb, int p, boolean u) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.05f, p / 100f);
        getWindow().setAttributes(lp);
      }
    });
    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
    SeekBar vol = new SeekBar(this);
    vol.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    vol.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
    vol.setOnSeekBarChangeListener(new Sk() {
      public void onProgressChanged(SeekBar sb, int p, boolean u) {
        am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0);
      }
    });
    card.addView(batteryCard);
    card.addView(tv("Brilho"));
    card.addView(br);
    card.addView(tv("Volume"));
    card.addView(vol);
    card.addView(tv("Resolução"));
    LinearLayout row = new LinearLayout(this);
    String[] nomes = {"Alta", "Média", "Baixa"};
    float[] rs = {1f, 0.67f, 0.5f};
    for (int k = 0; k < 3; k++) {
      Button bt = new Button(this);
      bt.setText(nomes[k]);
      final float r = rs[k];
      bt.setOnClickListener(v -> { res = r; setRes(r); });
      row.addView(bt, new LinearLayout.LayoutParams(0, -2, 1));
    }
    card.addView(row);
    FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(300), -2, Gravity.TOP | Gravity.END);
    cp.setMargins(0, dp(32), dp(8), 0);
    root.addView(card, cp);
    gear.setPadding(dp(10), dp(4), dp(10), dp(4));
    gear.setOnClickListener(v -> {
      vol.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
      card.setVisibility(card.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
    });
  }

  @Override public void onBackPressed() { moveTaskToBack(true); }

  @Override protected void onDestroy() {
    if (batRx != null) try { unregisterReceiver(batRx); } catch (Exception e) { }
    if (linux != null) linux.destroy();
    super.onDestroy();
  }
}

package br.tos.linux;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;

public class MainActivity extends Activity {
  private TextView status;
  private Process linux;

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    status = new TextView(this);
    status.setTextSize(20);
    status.setPadding(48, 48, 48, 48);
    setContentView(status);
    new Thread(() -> {
      try { boot(); } catch (Exception e) { say("Erro: " + e); }
    }).start();
  }

  @Override public void onWindowFocusChanged(boolean f) {
    getWindow().getDecorView().setSystemUiVisibility(
      View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
      | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
  }

  private void say(String s) { runOnUiThread(() -> status.setText(s)); }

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

  private void boot() throws Exception {
    File root = new File(getFilesDir(), "rootfs");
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
      say("Instalando (alguns minutos, não feche)...");
      root.mkdirs();
      int r = proot(Arrays.asList("/system/bin/tar", "-xzf", tar.getPath(),
          "-C", root.getPath())).start().waitFor();
      if (r != 0) throw new IOException("tar falhou: " + r);
      tar.delete();
      ok.createNewFile();
    }
    File dns = new File(root, "etc/resolv.conf");
    dns.delete();
    Files.write(dns.toPath(), "nameserver 1.1.1.1\nnameserver 8.8.8.8\n".getBytes());
    try (InputStream in = getAssets().open("start.sh")) {
      Files.copy(in, new File(root, "start.sh").toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    String senha = UUID.randomUUID().toString().substring(0, 8);
    say("Ligando o TOS...");
    linux = proot(Arrays.asList("--kill-on-exit", "--sysvipc", "-0",
        "-r", root.getPath(), "-b", "/dev", "-b", "/proc", "-b", "/sys",
        "-b", root.getPath() + "/tmp:/dev/shm", "-w", "/root",
        "/usr/bin/env", "-i", "HOME=/root", "USER=root", "LANG=C.UTF-8", "TERM=xterm-256color",
        "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
        "/bin/bash", "/start.sh", senha)).start();
    for (int i = 0; ; i++) {
      try (Socket s = new Socket("127.0.0.1", 6080)) { break; }
      catch (IOException e) {
        if (i > 60 || !linux.isAlive()) throw new IOException("o Linux não iniciou, veja log.txt");
        Thread.sleep(1000);
      }
    }
    Thread.sleep(2000);
    runOnUiThread(() -> {
      WebView w = new WebView(this);
      w.getSettings().setJavaScriptEnabled(true);
      w.getSettings().setDomStorageEnabled(true);
      setContentView(w);
      w.loadUrl("http://127.0.0.1:6080/vnc.html?autoconnect=1&resize=remote&password=" + senha);
      w.requestFocus();
    });
  }

  @Override protected void onDestroy() {
    if (linux != null) linux.destroy();
    super.onDestroy();
  }
}

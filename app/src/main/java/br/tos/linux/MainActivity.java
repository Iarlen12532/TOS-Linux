package br.tos.linux;

import android.app.Activity;
import android.os.Bundle;
import android.system.Os;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.TextView;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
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
    startForegroundService(new android.content.Intent(this, KeepAlive.class));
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
      byte[] d = Files.readAllBytes(new File(getFilesDir(), "log.txt").toPath());
      String s = new String(d);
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
      say("Instalando o sistema...");
      root.mkdirs();
      extract(tar, root);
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
        if (i > 60 || !linux.isAlive()) throw new IOException("o Linux não iniciou");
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

  @Override public void onBackPressed() { moveTaskToBack(true); }

  @Override protected void onDestroy() {
    if (linux != null) linux.destroy();
    super.onDestroy();
  }
}

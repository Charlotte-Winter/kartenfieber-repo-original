package at.kartenfieber;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Sucht beim Start das neueste GitHub-Release und installiert es. */
final class Updater {
    private static final String ACTION = "at.kartenfieber.INSTALL";
    private final Activity activity;
    private BroadcastReceiver receiver;

    Updater(Activity activity) { this.activity = activity; }

    private static HttpURLConnection open(String file) throws IOException {
        URL url = new URL("https://github.com/" + BuildConfig.REPO + "/releases/latest/download/" + file);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        return c;
    }

    void check() {
        if (BuildConfig.REPO.isEmpty()) return;
        new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(open("version.txt").getInputStream()))) {
                int latest = Integer.parseInt(in.readLine().trim());
                if (latest > BuildConfig.VERSION_CODE) activity.runOnUiThread(() -> ask(latest));
            } catch (IOException | RuntimeException ignored) {
                // Offline: einfach weiterspielen
            }
        }).start();
    }

    private void ask(int version) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new AlertDialog.Builder(activity)
                .setTitle("Update verfügbar")
                .setMessage("Version " + version + " jetzt installieren?")
                .setPositiveButton("Installieren", (d, i) -> download())
                .setNegativeButton("Später", null)
                .show();
    }

    private void toast(String text) {
        activity.runOnUiThread(() -> Toast.makeText(activity, text, Toast.LENGTH_LONG).show());
    }

    private void download() {
        register();
        toast("Update wird geladen ...");
        new Thread(() -> {
            PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(activity.getPackageName());
            try {
                int id = installer.createSession(params);
                try (PackageInstaller.Session session = installer.openSession(id)) {
                    try (InputStream in = open("kartenfieber.apk").getInputStream();
                         OutputStream out = session.openWrite("app.apk", 0, -1)) {
                        byte[] buffer = new byte[65536];
                        int n;
                        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
                        session.fsync(out);
                    }
                    Intent intent = new Intent(ACTION).setPackage(activity.getPackageName());
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                    if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                    session.commit(PendingIntent.getBroadcast(activity, id, intent, flags).getIntentSender());
                } catch (IOException | RuntimeException e) {
                    installer.abandonSession(id);
                    throw e;
                }
            } catch (IOException | RuntimeException e) {
                toast("Update fehlgeschlagen: " + e.getMessage());
            }
        }).start();
    }

    @SuppressWarnings({"deprecation", "UnspecifiedRegisterReceiverFlag"})
    private void register() {
        if (receiver != null) return;
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) activity.startActivity(confirm);
                } else if (status != PackageInstaller.STATUS_SUCCESS) {
                    toast("Update nicht installiert: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                }
            }
        };
        IntentFilter filter = new IntentFilter(ACTION);
        if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else activity.registerReceiver(receiver, filter);
    }

    void close() {
        if (receiver != null) activity.unregisterReceiver(receiver);
        receiver = null;
    }
}

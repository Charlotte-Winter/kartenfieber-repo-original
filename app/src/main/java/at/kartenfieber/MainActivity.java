package at.kartenfieber;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

public class MainActivity extends Activity implements Net.Listener {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Executor main = handler::post;
    private LinearLayout root;
    private ScrollView scroll;
    private Net.Session session;
    private Net.Finder finder;
    private WifiManager.MulticastLock lock;
    private String name = "";
    private Updater updater;
    private String lastTop = "";

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        lock = wifi.createMulticastLock("kartenfieber");
        lock.acquire();
        name = getPreferences(MODE_PRIVATE).getString("name", "");

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));
        Theme.use(getPreferences(MODE_PRIVATE).getInt("theme", 0));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.setBackground(Theme.background());
        scroll.addView(root);
        setContentView(scroll);
        showMenu();
        updater = new Updater(this);
        updater.check();
    }

    private void showMenu() {
        leave();
        root.removeAllViews();
        Theme.title(text("KARTEN\nFIEBER", 40));
        EditText input = new EditText(this);
        input.setHint("Dein Name");
        input.setSingleLine();
        input.setText(name);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.GRAY);
        root.addView(input, new LinearLayout.LayoutParams(-1, -2));
        button("Spiel eröffnen", v -> { saveName(input); host(); });
        button("Spiel beitreten", v -> { saveName(input); showSearch(); });
        button("Design: " + Theme.NAMES[Theme.current], v -> { saveName(input); chooseTheme(); });
        text("Alle Geräte müssen im selben WLAN sein.", 14);
        text("Version " + BuildConfig.VERSION_CODE, 12).setAlpha(0.5f);
    }

    private void chooseTheme() {
        new AlertDialog.Builder(this)
                .setTitle("Design wählen")
                .setItems(Theme.NAMES, (d, i) -> {
                    Theme.use(i);
                    getPreferences(MODE_PRIVATE).edit().putInt("theme", i).apply();
                    scroll.setBackground(Theme.background());
                    showMenu();
                })
                .show();
    }

    private void saveName(EditText input) {
        name = Net.clean(input.getText().toString());
        getPreferences(MODE_PRIVATE).edit().putString("name", name).apply();
    }

    private void host() {
        try {
            session = new Net.Host(name, main, this);
        } catch (IOException e) {
            toast("Spiel konnte nicht geöffnet werden: " + e.getMessage());
        }
    }

    private void showSearch() {
        root.removeAllViews();
        text("Spiele im WLAN", 24);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list, new LinearLayout.LayoutParams(-1, -2));
        Set<String> seen = new HashSet<>();
        finder = new Net.Finder(main, (address, host) -> {
            if (!seen.add(address)) return;
            Button b = new Button(this);
            b.setText("Bei " + host + " mitspielen");
            Theme.button(b);
            b.setOnClickListener(v -> join(address));
            list.addView(b);
        });
        text("Nichts gefunden? IP-Adresse des Hosts eingeben:", 14);
        EditText ip = new EditText(this);
        ip.setHint("z. B. 192.168.0.23");
        ip.setSingleLine();
        ip.setTextColor(Color.WHITE);
        ip.setHintTextColor(Color.GRAY);
        root.addView(ip, new LinearLayout.LayoutParams(-1, -2));
        button("Verbinden", v -> join(ip.getText().toString().trim()));
        button("Zurück", v -> showMenu());
    }

    private void join(String address) {
        if (address.isEmpty()) return;
        leave();
        root.removeAllViews();
        text("Verbinde ...", 24);
        button("Abbrechen", v -> showMenu());
        session = new Net.Client(address, name, main, this);
    }

    @Override public void onState(Net.State s) {
        if (isFinishing() || session == null) return;
        root.removeAllViews();
        boolean isHost = session instanceof Net.Host;
        if (s.top.equals("--")) {
            showLobby(s, isHost);
            return;
        }
        StringBuilder players = new StringBuilder();
        for (int i = 0; i < s.ids.size(); i++) {
            players.append(s.ids.get(i) == s.currentId ? "▶ " : "   ")
                   .append(s.names.get(i)).append(": ").append(s.counts.get(i)).append(" Karten\n");
        }
        text(players.toString().trim(), 16).setBackground(Theme.box(Theme.PANEL, dp(18)));
        text(s.message, 18);
        View top = new Theme.Card(this, s.top, true);
        root.addView(top, new LinearLayout.LayoutParams(dp(115), dp(165)));
        if (!s.top.equals(lastTop)) {
            lastTop = s.top;
            top.setScaleX(1.35f);
            top.setScaleY(1.35f);
            top.setRotation(-12);
            top.animate().scaleX(1).scaleY(1).rotation(0).setDuration(250);
        }
        text("Farbe: " + colorName(s.color), 18).setTextColor(Theme.color(s.color));

        boolean mine = s.running && s.currentId == s.myId;
        if (s.running) text(mine ? "Du bist dran!" : "Warte ...", 22);

        LinearLayout hand = new LinearLayout(this);
        List<String> cards = new ArrayList<>(s.hand);
        // Nach dem Ziehen ist die neue Karte die letzte in der (unsortierten) Hand
        String drawn = s.drew && mine && !cards.isEmpty() ? cards.get(cards.size() - 1) : null;
        Collections.sort(cards);
        for (String c : cards) {
            boolean ok = mine && Game.matches(c, s.top, s.color) && (drawn == null || drawn.equals(c));
            View b = new Theme.Card(this, c, ok);
            if (ok) b.setOnClickListener(v -> choose(c));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(82), dp(122));
            p.setMargins(dp(3), 0, dp(3), 0);
            hand.addView(b, p);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(hand);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        if (mine) {
            if (s.drew) button("Passen", v -> session.pass());
            else button("Karte ziehen", v -> session.draw());
            if (s.hand.size() == 2) button("Letzte!", v -> session.call());
        }
        if (!s.running && isHost) {
            if (s.ids.size() > 1) button("Neue Runde", v -> ((Net.Host) session).start());
        } else if (!s.running) {
            text("Der Host kann eine neue Runde starten.", 14);
        }
        button("Spiel verlassen", v -> confirmLeave());
    }

    private void showLobby(Net.State s, boolean isHost) {
        text("Warteraum", 24);
        text(String.join("\n", s.names), 20);
        if (isHost) {
            text("Deine IP: " + Net.localAddresses(), 14);
            if (s.ids.size() > 1) button("Spiel starten", v -> ((Net.Host) session).start());
            else text("Mindestens 2 Spieler nötig", 14);
        } else {
            text("Warte, bis der Host startet ...", 14);
        }
        button("Verlassen", v -> showMenu());
    }

    private void choose(String c) {
        Net.Session current = session;
        if (c.charAt(0) != 'W') {
            current.play(c, c.charAt(0));
            return;
        }
        String colors = "RGBY";
        new AlertDialog.Builder(this)
                .setTitle("Welche Farbe?")
                .setItems(new String[]{"Rot", "Grün", "Blau", "Gelb"},
                        (d, i) -> current.play(c, colors.charAt(i)))
                .show();
    }

    private static String colorName(char c) {
        return c == 'R' ? "Rot" : c == 'G' ? "Grün" : c == 'B' ? "Blau" : "Gelb";
    }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(6), 0, dp(6));
        root.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private void button(String label, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(action);
        Theme.button(b);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(6), 0, dp(6));
        root.addView(b, p);
    }

    private void confirmLeave() {
        new AlertDialog.Builder(this)
                .setMessage(session instanceof Net.Host ? "Spiel für alle beenden?" : "Spiel verlassen?")
                .setPositiveButton("Ja", (d, i) -> showMenu())
                .setNegativeButton("Nein", null)
                .show();
    }

    @Override public void onClosed(String reason) {
        toast(reason);
        showMenu();
    }

    @Override @SuppressWarnings("deprecation") public void onBackPressed() {
        if (session != null) confirmLeave();
        else if (finder != null) showMenu();
        else super.onBackPressed();
    }

    private void leave() {
        if (finder != null) finder.close();
        finder = null;
        if (session != null) session.close();
        session = null;
    }

    @Override protected void onDestroy() {
        leave();
        if (updater != null) updater.close();
        if (lock.isHeld()) lock.release();
        super.onDestroy();
    }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

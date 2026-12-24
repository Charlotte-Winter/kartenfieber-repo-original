package at.kartenfieber;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Spielregeln, ohne Android-Abhaengigkeiten. Laeuft nur beim Host. */
public class Game {
    // Karte = zwei Zeichen: Farbe (R,G,B,Y,W) + Wert (0-9, S=Aussetzen, V=Richtungswechsel, D=+2, W=Wunsch, F=+4)
    public static class Player {
        public final int id;
        public final String name;
        public final List<String> hand = new ArrayList<>();
        boolean called;
        Player(int id, String name) { this.id = id; this.name = name; }
    }

    public final List<Player> players = new ArrayList<>();
    private final List<String> draw = new ArrayList<>();
    private final List<String> discard = new ArrayList<>();
    private final Random random = new Random();

    public boolean running;
    public int turn;          // Index in players
    public int direction = 1;
    public char color = 'R';
    public boolean drewThisTurn;
    public String message = "Warte auf Mitspieler";

    public void addPlayer(int id, String name) { players.add(new Player(id, name)); }

    public Player byId(int id) {
        for (Player p : players) if (p.id == id) return p;
        return null;
    }

    public String top() { return discard.isEmpty() ? "--" : discard.get(discard.size() - 1); }

    public int currentId() { return running ? players.get(turn).id : -1; }

    public void start() {
        if (players.size() < 2) return;
        draw.clear();
        discard.clear();
        for (char c : "RGBY".toCharArray()) {
            draw.add(c + "0");
            for (char v : "123456789SVD".toCharArray()) {
                draw.add("" + c + v);
                draw.add("" + c + v);
            }
        }
        for (int i = 0; i < 4; i++) { draw.add("WW"); draw.add("WF"); }
        Collections.shuffle(draw, random);
        for (Player p : players) {
            p.hand.clear();
            p.called = false;
            give(p, 7);
        }
        // Erste offene Karte ist immer eine Zahl
        int i = 0;
        while (!Character.isDigit(draw.get(i).charAt(1))) i++;
        String first = draw.remove(i);
        discard.add(first);
        color = first.charAt(0);
        turn = random.nextInt(players.size());
        direction = 1;
        drewThisTurn = false;
        running = true;
        message = players.get(turn).name + " beginnt";
    }

    public static boolean matches(String card, String top, char color) {
        return card.charAt(0) == 'W' || card.charAt(0) == color || card.charAt(1) == top.charAt(1);
    }

    public boolean play(int id, String card, char wish) {
        if (!running || currentId() != id) return false;
        Player p = players.get(turn);
        if (!p.hand.contains(card) || !matches(card, top(), color)) return false;
        // Nach dem Ziehen darf nur die gezogene Karte gelegt werden
        if (drewThisTurn && !card.equals(p.hand.get(p.hand.size() - 1))) return false;
        if (card.charAt(0) == 'W' && "RGBY".indexOf(wish) < 0) return false;

        p.hand.remove(card);
        discard.add(card);
        color = card.charAt(0) == 'W' ? wish : card.charAt(0);
        message = p.name + " hat gelegt";

        if (p.hand.isEmpty()) {
            running = false;
            message = p.name + " gewinnt!";
            return true;
        }
        if (p.hand.size() == 1) {
            if (p.called) {
                message = p.name + ": Letzte Karte!";
            } else {
                give(p, 2);
                message = p.name + " hat \"Letzte!\" vergessen: +2";
            }
        }
        p.called = false;

        switch (card.charAt(1)) {
            case 'S':
                advance(2);
                break;
            case 'V':
                direction = -direction;
                advance(players.size() == 2 ? 2 : 1);
                break;
            case 'D':
                penalty(2);
                break;
            case 'F':
                penalty(4);
                break;
            default:
                advance(1);
        }
        return true;
    }

    /** Eine Karte ziehen. Passt sie nicht, ist sofort der Naechste dran. */
    public boolean draw(int id) {
        if (!running || currentId() != id || drewThisTurn) return false;
        Player p = players.get(turn);
        int before = p.hand.size();
        give(p, 1);
        p.called = false;
        message = p.name + " zieht eine Karte";
        if (p.hand.size() > before && matches(p.hand.get(p.hand.size() - 1), top(), color)) {
            drewThisTurn = true;
        } else {
            advance(1);
        }
        return true;
    }

    public boolean pass(int id) {
        if (!running || currentId() != id || !drewThisTurn) return false;
        message = players.get(turn).name + " passt";
        advance(1);
        return true;
    }

    /** "Letzte!" ansagen, bevor die vorletzte Karte gelegt wird. */
    public boolean call(int id) {
        if (!running || currentId() != id) return false;
        Player p = players.get(turn);
        if (p.hand.size() != 2) return false;
        p.called = true;
        message = p.name + " ruft \"Letzte!\"";
        return true;
    }

    public void removePlayer(int id) {
        Player p = byId(id);
        if (p == null) return;
        int index = players.indexOf(p);
        players.remove(index);
        draw.addAll(0, p.hand);
        message = p.name + " ist weg";
        if (!running) return;
        if (players.size() < 2) {
            running = false;
            turn = 0;
            message = p.name + " ist weg. Runde beendet.";
            return;
        }
        if (index < turn) {
            turn--;
        } else if (index == turn) {
            drewThisTurn = false;
            turn = direction == 1 ? index % players.size() : Math.floorMod(index - 1, players.size());
        }
    }

    private void penalty(int count) {
        advance(1);
        Player victim = players.get(turn);
        give(victim, count);
        message = victim.name + " zieht " + count + " und setzt aus";
        advance(1);
    }

    private void advance(int steps) {
        turn = Math.floorMod(turn + direction * steps, players.size());
        drewThisTurn = false;
    }

    private void give(Player p, int count) {
        for (int i = 0; i < count; i++) {
            if (draw.isEmpty() && discard.size() > 1) {
                String keep = discard.remove(discard.size() - 1);
                draw.addAll(discard);
                discard.clear();
                discard.add(keep);
                Collections.shuffle(draw, random);
            }
            if (draw.isEmpty()) return;
            p.hand.add(draw.remove(draw.size() - 1));
        }
    }
}

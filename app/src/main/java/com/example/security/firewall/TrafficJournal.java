package com.example.security.firewall;

import java.util.ArrayDeque;

/** In-memory, opt-in. The event API cannot accept hosts, IPs, package names, identifiers or content. */
public final class TrafficJournal {
    public enum Mode { OFF, BLOCKS, DNS, VOLUME }
    public enum Event { ALLOWED, ERROR, MALWARE, SCAM, TRACKING, RISK }
    public static final int CAP = 256;
    private Mode mode = Mode.OFF;
    private final ArrayDeque<String> rows = new ArrayDeque<>();
    private long rx = -1, tx = -1;
    private int blocked, allowed, errors, samples;

    public synchronized void configure(Mode option) {
        if (option == null) throw new IllegalArgumentException();
        mode = option;
        clear();
    }

    public synchronized void clear() {
        rows.clear();
        rx = tx = -1;
        blocked = allowed = errors = samples = 0;
    }

    public synchronized void event(long time, Event event) {
        if (mode == Mode.OFF || mode == Mode.VOLUME) return;
        if (event == Event.ALLOWED || event == Event.ERROR) {
            if (mode != Mode.DNS) return;
            if (event == Event.ERROR) errors++; else allowed++;
        } else {
            blocked++;
        }
        add(time, event.name() + ",,");
    }

    public synchronized void volume(long time, long received, long sent) {
        if (mode != Mode.VOLUME) return;
        if (rx >= 0 && tx >= 0 && received >= rx && sent >= tx) {
            add(time, "VOLUME," + (received - rx) + "," + (sent - tx));
            samples++;
        }
        rx = received;
        tx = sent;
    }

    private void add(long time, String data) {
        if (rows.size() >= CAP) rows.removeFirst();
        rows.addLast((time / 60000L) + "," + data);
    }

    public synchronized int size() { return rows.size(); }
    public synchronized String csv() {
        StringBuilder data = new StringBuilder("unix_minute,event,rx_bytes,tx_bytes\n");
        for (String row : rows) data.append(row).append('\n');
        return data.toString();
    }

    /** Session counts only, never raw time series. */
    public synchronized String summary() {
        switch (mode) {
            case BLOCKS: return "DNS-Sperren " + blocked;
            case DNS: return "DNS-Sperren " + blocked + ", weitergeleitet " + allowed + ", Fehler " + errors;
            case VOLUME: return "Volumen-Messintervalle " + samples;
            default: return "Protokoll aus";
        }
    }
}

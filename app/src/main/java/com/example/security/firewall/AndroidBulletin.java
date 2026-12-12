package com.example.security.firewall;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

/** Explicit public lookup. Never includes a local version, host, user ID or diagnosis in the request. */
public final class AndroidBulletin {
    public static final String INDEX = "https://source.android.com/docs/security/bulletin";
    private static final Pattern ID = Pattern.compile("\\bCVE-[0-9]{4}-[0-9]{4,8}\\b");
    public final String date;
    public final int references;
    public final String types;

    private AndroidBulletin(String date, int references, String types) {
        this.date = date;
        this.references = references;
        this.types = types;
    }

    public String url() { return INDEX + "/" + date.substring(0, 4) + "/" + date; }
    public String summary() { return "Android Bulletin " + date + " · " + references + " CVE-Verweise · " + types; }

    static AndroidBulletin parse(String date, String html) throws IOException {
        if (!date.matches("20[0-9]{2}-(0[1-9]|1[0-2])-01") || !html.contains(date) ||
                !html.contains("Android Security Bulletin") || html.length() > 1048576)
            throw new IOException("Unrecognized bulletin");
        Set<String> ids = new HashSet<>();
        Matcher matcher = ID.matcher(html);
        while (matcher.find()) {
            ids.add(matcher.group());
            if (ids.size() > 2000) throw new IOException("Oversized bulletin");
        }
        if (ids.isEmpty()) throw new IOException("No references");
        StringBuilder kinds = new StringBuilder();
        for (String code : new String[]{"EoP", "RCE", "ID", "DoS"}) {
            if (Pattern.compile(">\\s*" + code + "\\s*<").matcher(html).find()) {
                if (kinds.length() > 0) kinds.append(", ");
                kinds.append(code);
            }
        }
        return new AndroidBulletin(date, ids.size(), kinds.length() == 0 ? "Typen offen" : kinds.toString());
    }

    public static AndroidBulletin lookup() throws IOException {
        Calendar clock = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        clock.set(Calendar.DAY_OF_MONTH, 1);
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        format.setTimeZone(clock.getTimeZone());
        for (int attempt = 0; attempt < 2; attempt++, clock.add(Calendar.MONTH, -1)) {
            String date = format.format(clock.getTime());
            URL url = new URL(INDEX + "/" + date.substring(0, 4) + "/" + date + "?hl=en");
            HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setUseCaches(false);
                int status = conn.getResponseCode();
                if (status == 404) continue;
                if (status != 200) throw new IOException("Bulletin unavailable");
                try (InputStream input = conn.getInputStream()) {
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    long start = System.nanoTime();
                    while ((n = input.read(buf)) != -1) {
                        if (n + data.size() > 1048576 || System.nanoTime() - start > 10000000000L)
                            throw new IOException("Budget exceeded");
                        data.write(buf, 0, n);
                    }
                    return parse(date, new String(data.toByteArray(), StandardCharsets.UTF_8));
                }
            } finally { conn.disconnect(); }
        }
        throw new IOException("No current bulletin");
    }
}

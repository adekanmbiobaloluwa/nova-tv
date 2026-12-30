package com.gathin.tvhome;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** A tiny web server on the home network for the phone page. Plain Java, so it can be tested off the TV. */
final class RemoteServer {
    interface Asker {
        String ask(String question);

        String spotify(Map<String, String> form);

        String avatar(byte[] picture);

        String key(String key);

        String city(String city);
    }

    private static final int MAX_BODY = 4096;
    private static final int MAX_PICTURE = 600000;
    private static final int MAX_WRONG = 10;
    private static final long LOCK_MS = 5 * 60 * 1000L;

    /** What the phone page calls the AI. */
    static volatile String aiName = "Nova";

    private final String code;
    private final Asker asker;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private ServerSocket socket;
    private int wrong;
    private long lockedUntil;

    RemoteServer(String code, Asker asker) {
        this.code = code;
        this.asker = asker;
    }

    void start(int port) throws IOException {
        socket = new ServerSocket(port);
        Thread accept = new Thread(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket client = socket.accept();
                    workers.execute(() -> serve(client));
                } catch (IOException e) {
                    return;
                }
            }
        }, "nova-remote");
        accept.setDaemon(true);
        accept.start();
    }

    private void serve(Socket client) {
        try (Socket s = client) {
            s.setSoTimeout(10000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            String request = line(in);
            int length = 0;
            for (String h; !(h = line(in)).isEmpty(); ) {
                if (h.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                    length = Integer.parseInt(h.substring(15).trim());
                }
            }
            if (request.startsWith("GET / ")) {
                send(s, "200 OK", "text/html", PAGE.replace("<title>Nova</title>", "<title>" + aiName + "</title>")
                        .replace("<h1>NOVA</h1>", "<h1>" + aiName.toUpperCase(Locale.ROOT) + "</h1>")
                        .replace("Ask Nova,", "Ask " + aiName + ","));
            } else if ((request.startsWith("POST /ask ") || request.startsWith("POST /spotify ")
                    || request.startsWith("POST /avatar ") || request.startsWith("POST /key ") || request.startsWith("POST /city ")) && length > 0
                    && length <= (request.startsWith("POST /avatar ") ? MAX_PICTURE : MAX_BODY)) {
                byte[] body = new byte[length];
                new DataInputStream(in).readFully(body);
                Map<String, String> form = form(new String(body, StandardCharsets.UTF_8));
                String problem = check(form.get("code"));
                String question = form.getOrDefault("q", "").trim();
                if (problem != null) send(s, "403 Forbidden", "text/plain", problem);
                else if (request.startsWith("POST /avatar ")) {
                    byte[] picture = Base64.getDecoder().decode(form.getOrDefault("picture", ""));
                    send(s, "200 OK", "text/plain", asker.avatar(picture));
                }
                else if (request.startsWith("POST /key ")) {
                    send(s, "200 OK", "text/plain", asker.key(form.getOrDefault("key", "").trim()));
                }
                else if (request.startsWith("POST /city ")) {
                    send(s, "200 OK", "text/plain", asker.city(form.getOrDefault("city", "").trim()));
                }
                else if (request.startsWith("POST /spotify ")) send(s, "200 OK", "text/plain", asker.spotify(form));
                else if (question.isEmpty()) send(s, "200 OK", "text/plain", "Ask me something.");
                else send(s, "200 OK", "text/plain", asker.ask(question));
            } else {
                send(s, "404 Not Found", "text/plain", "Not found");
            }
        } catch (IOException | RuntimeException ignored) {
            // A broken request only ends its own connection.
        }
    }

    private synchronized String check(String given) {
        long now = System.currentTimeMillis();
        if (now < lockedUntil) return "Too many wrong codes. Wait five minutes.";
        if (code.equals(given)) {
            wrong = 0;
            return null;
        }
        if (++wrong >= MAX_WRONG) {
            wrong = 0;
            lockedUntil = now + LOCK_MS;
        }
        return "Wrong code. Check the code on your TV.";
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) != -1 && c != '\n'; ) {
            if (c != '\r') b.append((char) c);
            if (b.length() > 2000) throw new IOException("line too long");
        }
        return b.toString();
    }

    private static Map<String, String> form(String body) throws UnsupportedEncodingException {
        Map<String, String> map = new HashMap<>();
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) map.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), "UTF-8"));
        }
        return map;
    }

    private static void send(Socket s, String status, String type, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        OutputStream out = s.getOutputStream();
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static final String PAGE = "<!doctype html><html><head><meta charset=utf-8>"
            + "<meta name=viewport content='width=device-width,initial-scale=1'><title>Nova</title><style>"
            + "body{margin:0;min-height:100vh;background:linear-gradient(160deg,#1b2a5e,#3b1f5c 60%,#0b0b18);"
            + "color:#fff;font:17px -apple-system,sans-serif;padding:20px;box-sizing:border-box}"
            + "h1{letter-spacing:.3em;font-size:22px}input,button{font:inherit;box-sizing:border-box;width:100%;"
            + "border-radius:22px;border:1px solid #ffffff55;background:#ffffff22;color:#fff;padding:14px 18px;"
            + "margin-bottom:10px}button{background:#fff;color:#111;font-weight:600}"
            + "p{background:#ffffff1a;border-radius:18px;padding:12px 16px}p.me{background:#ffffff38;margin-left:40px}"
            + "</style></head><body><h1>NOVA</h1>"
            + "<input id=c inputmode=numeric placeholder='Code shown on your TV'>"
            + "<form id=f><input id=q placeholder='Ask Nova, or use the keyboard mic' autocomplete=off>"
            + "<button>Send</button></form><div id=log></div>"
            + "<details><summary>AI key</summary><p>Paste your Gemini key once. It is saved on your TV only.</p>"
            + "<input id=k type=password placeholder='Gemini key' autocomplete=off><button id=ks>Save key</button>"
            + "<p id=km>Not saved from this phone yet.</p></details>"
            + "<details><summary>Weather city</summary><input id=cy placeholder='Your city, e.g. Ibadan'>"
            + "<button id=cys>Save city</button><p id=cym>Lagos is used until you change it.</p></details>"
            + "<details><summary>My picture</summary>"
            + "<p>Choose your Memoji or a photo.</p><input id=pic type=file accept='image/*'>"
            + "<p id=pm>No new picture yet.</p></details>"
            + "<details><summary>Connect Spotify</summary>"
            + "<p>In your Spotify developer app, use this Redirect URI: http://127.0.0.1:8765/callback</p>"
            + "<input id=cid placeholder='Spotify Client ID' autocomplete=off><button id=s1>1. Get sign-in link</button>"
            + "<a id=go target=_blank style='display:none;color:#7dffa8;font-size:20px'>2. Open Spotify sign-in</a>"
            + "<p>3. After you agree, the next page will not load. That is expected. Copy its whole address.</p>"
            + "<input id=back placeholder='Paste the address here' autocomplete=off><button id=s2>4. Finish</button>"
            + "<p id=sm>Not finished yet.</p></details><script>"
            + "var c=document.getElementById('c'),q=document.getElementById('q'),log=document.getElementById('log');"
            + "try{c.value=localStorage.novaCode||''}catch(e){}"
            + "function add(t,m){var p=document.createElement('p');p.textContent=t;if(m)p.className='me';"
            + "log.prepend(p);return p}"
            + "document.getElementById('f').onsubmit=function(e){e.preventDefault();var t=q.value.trim();if(!t)return;"
            + "try{localStorage.novaCode=c.value}catch(x){}add(t,true);var w=add('Thinking...');q.value='';"
            + "fetch('/ask',{method:'POST',body:new URLSearchParams({code:c.value.trim(),q:t})})"
            + ".then(function(r){return r.text()}).then(function(a){w.textContent=a})"
            + ".catch(function(){w.textContent='I cannot reach the TV. Is Nova Glass open, on the same Wi-Fi?'})}"
            + ";function sp(o){o.code=c.value.trim();try{localStorage.novaCode=c.value}catch(x){}"
            + "return fetch('/spotify',{method:'POST',body:new URLSearchParams(o)}).then(function(r){return r.text()})}"
            + "var sm=document.getElementById('sm'),go=document.getElementById('go');"
            + "document.getElementById('s1').onclick=function(){sp({client:document.getElementById('cid').value.trim()})"
            + ".then(function(a){if(a.indexOf('https://accounts.spotify.com/')===0){go.href=a;go.style.display='block';"
            + "sm.textContent='Tap the green link.'}else sm.textContent=a})};"
            + "document.getElementById('s2').onclick=function(){sm.textContent='Connecting...';"
            + "sp({address:document.getElementById('back').value}).then(function(a){sm.textContent=a})}"
            + ";var pm=document.getElementById('pm');document.getElementById('pic').onchange=function(){"
            + "var f=this.files[0];if(!f)return;var i=new Image();i.onload=function(){"
            + "var k=document.createElement('canvas');k.width=k.height=256;var m=Math.min(i.width,i.height);"
            + "k.getContext('2d').drawImage(i,(i.width-m)/2,(i.height-m)/2,m,m,0,0,256,256);pm.textContent='Sending...';"
            + "fetch('/avatar',{method:'POST',body:new URLSearchParams({code:c.value.trim(),"
            + "picture:k.toDataURL('image/png').split(',')[1]})}).then(function(r){return r.text()})"
            + ".then(function(a){pm.textContent=a}).catch(function(){pm.textContent='I cannot reach the TV.'});"
            + "URL.revokeObjectURL(i.src)};i.src=URL.createObjectURL(f)}"
            + ";var km=document.getElementById('km'),k=document.getElementById('k');"
            + "document.getElementById('ks').onclick=function(){km.textContent='Checking...';"
            + "fetch('/key',{method:'POST',body:new URLSearchParams({code:c.value.trim(),key:k.value.trim()})})"
            + ".then(function(r){return r.text()}).then(function(a){km.textContent=a;k.value=''})"
            + ".catch(function(){km.textContent='I cannot reach the TV.'})}"
            + ";var cym=document.getElementById('cym');document.getElementById('cys').onclick=function(){"
            + "cym.textContent='Checking...';fetch('/city',{method:'POST',body:new URLSearchParams({code:c.value.trim(),"
            + "city:document.getElementById('cy').value.trim()})}).then(function(r){return r.text()})"
            + ".then(function(a){cym.textContent=a}).catch(function(){cym.textContent='I cannot reach the TV.'})}"
            + "</script></body></html>";
}

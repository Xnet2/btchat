package il.btchat;

import android.app.Activity;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;

import il.btchat.Model.Msg;

/**
 * צפייה בסרטון. מהצ'אט: הסרטון מגיע מהמחשב בחלקים ומתחיל לרוץ כשהתחלה שלו הגיעה (סטרימינג).
 * מה"שמורים": מנגן ישר מהקובץ שבנגן, בלי חיבור.
 */
public final class VideoActivity extends Activity implements Vid.Listener, SurfaceHolder.Callback {
    private String gid, id, k, ct, title, savedFile;
    private int idx, vw, vh;
    private Vid.Entry entry;
    private MediaPlayer mp;
    private boolean surfaceReady, prepared, wantPlay = true, released;
    private SurfaceHolder holder;
    private SurfaceView surface;
    private FrameLayout videoBox;
    private TextView status, time;
    private Glyph playIcon;
    private View playBtn;
    private SeekBar seek;
    private boolean seeking;
    private final Handler h = new Handler();

    static void open(Activity a, String gid, Msg m, int i, String chatTitle) {
        JSONObject at = m.a == null ? null : m.a.optJSONObject(i);
        if (at == null) return;
        Intent in = new Intent(a, VideoActivity.class)
                .putExtra("g", gid).putExtra("id", m.id).putExtra("i", i)
                .putExtra("k", at.optString("k")).putExtra("ct", at.optString("ct"))
                .putExtra("w", at.optInt("w")).putExtra("h", at.optInt("h"))
                .putExtra("title", (m.me ? "את/ה" : Store.get(a).userName(m.s)) + (chatTitle != null && chatTitle.length() > 0 ? " · " + chatTitle : ""));
        a.startActivity(in);
    }

    static void openSaved(Activity a, Saved.Item it) {
        a.startActivity(new Intent(a, VideoActivity.class).putExtra("file", Saved.file(a, it).getPath())
                .putExtra("title", it.s + (it.n.length() > 0 ? " · " + it.n : "")).putExtra("sid", it.id).putExtra("i", it.i));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Th.load(this);
        Intent in = getIntent();
        savedFile = in.getStringExtra("file");
        gid = in.getStringExtra("g");
        id = in.getStringExtra("id");
        idx = in.getIntExtra("i", 0);
        k = in.getStringExtra("k");
        ct = in.getStringExtra("ct");
        vw = in.getIntExtra("w", 0);
        vh = in.getIntExtra("h", 0);
        title = in.getStringExtra("title");
        if (title == null) title = "";
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 21) { getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000); }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        // הסרטון: באמצע, ביחס הנכון
        videoBox = new FrameLayout(this) {
            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int bt) {
                int w = r - l, hh = bt - t;
                if (vw > 0 && vh > 0) {
                    float sc = Math.min(w / (float) vw, hh / (float) vh);
                    int sw = Math.round(vw * sc), sh = Math.round(vh * sc);
                    int x = (w - sw) / 2, y = (hh - sh) / 2;
                    surface.layout(x, y, x + sw, y + sh);
                } else surface.layout(0, 0, w, hh);
            }
        };
        surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        videoBox.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        videoBox.setOnClickListener(v -> togglePlay());
        root.addView(videoBox, new FrameLayout.LayoutParams(-1, -1));

        // באמצע: כפתור ניגון גדול והודעת מצב
        LinearLayout mid = Th.col(this);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout pb = new FrameLayout(this);
        pb.setBackgroundDrawable(Th.press(Th.round(0x99000000, Th.dp(this, 36)), Th.round(0xCC303134, Th.dp(this, 36))));
        playIcon = new Glyph(this, Glyph.PLAY, 0xFFFFFFFF);
        pb.addView(playIcon, new FrameLayout.LayoutParams(Th.dp(this, 36), Th.dp(this, 36), Gravity.CENTER));
        pb.setOnClickListener(v -> togglePlay());
        playBtn = pb;
        mid.addView(pb, Th.lp(Th.dp(this, 72), Th.dp(this, 72)));
        status = Th.center(Th.text(this, "", 15, 0xFFFFFFFF, false));
        status.setPadding(Th.dp(this, 16), Th.dp(this, 6), Th.dp(this, 16), Th.dp(this, 6));
        status.setBackgroundDrawable(Th.round(0x99000000, Th.dp(this, 16)));
        LinearLayout.LayoutParams sp = Th.lp(-2, -2);
        sp.topMargin = Th.dp(this, 14);
        mid.addView(status, sp);
        root.addView(mid, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // למעלה: סגירה, מי שלח, ושמירה / מחיקה
        LinearLayout top = Th.row(this);
        top.setPadding(Th.dp(this, 4), Th.dp(this, 8), Th.dp(this, 8), Th.dp(this, 8));
        top.setBackgroundDrawable(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xAA000000, 0x00000000}));
        top.addView(Th.iconButton(this, Glyph.CLOSE, 0xFFFFFFFF, v -> finish()));
        TextView tt = Th.text(this, title, 15, 0xFFFFFFFF, false);
        tt.setSingleLine(true);
        tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(tt, Th.lp(0, -2, 1));
        if (savedFile != null) {
            top.addView(Viewer.button(this, new Viewer.Action(Glyph.DELETE, "מחיקה", 0xFFFFFFFF, this::confirmDelete), null));
        } else {
            top.addView(Viewer.button(this, new Viewer.Action(Glyph.SAVE, "שמירה", 0xFFFFFFFF, this::save), null));
        }
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // למטה: סרגל ההתקדמות והזמן
        LinearLayout bottom = Th.col(this);
        bottom.setPadding(Th.dp(this, 12), Th.dp(this, 16), Th.dp(this, 12), Th.dp(this, 16));
        bottom.setBackgroundDrawable(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xAA000000, 0x00000000}));
        seek = new SeekBar(this);
        if (Build.VERSION.SDK_INT >= 17) seek.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);   // הזמן מתקדם משמאל לימין, כמו בכל נגן
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) showTime(p); }
            public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                if (mp != null && prepared) try { mp.seekTo(s.getProgress()); } catch (Exception ignored) { }
            }
        });
        bottom.addView(seek, Th.lp(-1, -2));
        time = Th.text(this, "", 13, 0xFFE0E0E0, false);
        time.setPadding(Th.dp(this, 12), Th.dp(this, 2), Th.dp(this, 12), 0);
        bottom.addView(time, Th.lp(-1, -2));
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        setContentView(root);

        if (savedFile == null) {
            File full = Vid.completeFile(this, id, idx);
            if (full != null) { savedFile = null; localFile = full; }
            else {
                entry = Vid.get(this, id, idx, k == null ? "" : k, ct == null ? "" : ct);
                Vid.listener = this;
                if (!LinkService.connected() && !entry.complete()) setStatus("הנגן לא מחובר למחשב");
                else {
                    Vid.start(this, entry);
                    videoChanged(entry);
                }
            }
        } else localFile = new File(savedFile);
        if (localFile != null && !localFile.exists()) { setStatus("הקובץ לא נמצא"); localFile = null; }
        h.post(tick);
    }

    private File localFile;

    @Override
    public void surfaceCreated(SurfaceHolder sh) {
        holder = sh;
        surfaceReady = true;
        if (mp != null) try { mp.setDisplay(sh); } catch (Exception ignored) { }
        else maybeStart();
    }

    @Override
    public void surfaceChanged(SurfaceHolder sh, int f, int w, int hh) { }

    @Override
    public void surfaceDestroyed(SurfaceHolder sh) {
        surfaceReady = false;
        if (mp != null) try { mp.setDisplay(null); } catch (Exception ignored) { }
    }

    /** מתחילים לנגן כשיש משטח תצוגה, ויש קובץ מלא או (באנדרואיד 6 ומעלה) מספיק מידע לסטרימינג. */
    private void maybeStart() {
        if (mp != null || released || !surfaceReady) return;
        try {
            if (localFile == null && entry != null && entry.complete() && entry.file.exists()) localFile = entry.file;
            MediaPlayer p;
            if (localFile != null) {
                p = new MediaPlayer();
                p.setDataSource(localFile.getPath());
            } else if (entry != null && entry.size > 0 && Build.VERSION.SDK_INT >= 23) {
                p = new MediaPlayer();
                p.setDataSource(new VidSource(entry));
            } else return;
            mp = p;
            p.setDisplay(holder);
            p.setScreenOnWhilePlaying(true);
            p.setOnPreparedListener(x -> {
                prepared = true;
                seek.setMax(Math.max(1, x.getDuration()));
                if (wantPlay) x.start();
                updateUi();
            });
            p.setOnVideoSizeChangedListener((x, w, hh) -> { if (w > 0 && hh > 0) { vw = w; vh = hh; videoBox.requestLayout(); } });
            p.setOnCompletionListener(x -> { wantPlay = false; updateUi(); });
            p.setOnInfoListener((x, what, extra) -> { updateUi(); return false; });
            p.setOnErrorListener((x, what, extra) -> {
                String err = entry != null && entry.err.length() > 0 ? entry.err : "";
                setStatus(err.length() > 0 ? "הסרטון לא נטען: " + err : (LinkService.connected() || localFile != null ? "לא ניתן לנגן את הסרטון" : "החיבור למחשב נותק"));
                releasePlayer();
                return true;
            });
            setStatus("מתחיל לנגן…");
            p.prepareAsync();
        } catch (Exception e) {
            setStatus("לא ניתן לנגן את הסרטון");
            releasePlayer();
        }
    }

    private void releasePlayer() {
        MediaPlayer p = mp;
        mp = null;
        prepared = false;
        if (p != null) try { p.release(); } catch (Exception ignored) { }
    }

    private void togglePlay() {
        if (mp == null) {
            // אחרי שגיאה / ניתוק: ניסיון נוסף
            if (entry != null && localFile == null) {
                if (!LinkService.connected()) { Toast.makeText(this, "הנגן לא מחובר למחשב", Toast.LENGTH_SHORT).show(); return; }
                Vid.start(this, entry);
                videoChanged(entry);
            }
            maybeStart();
            return;
        }
        if (!prepared) return;
        try {
            if (mp.isPlaying()) { mp.pause(); wantPlay = false; }
            else { mp.start(); wantPlay = true; }
        } catch (Exception ignored) { }
        updateUi();
    }

    @Override
    public void videoChanged(Vid.Entry e) {
        if (e != entry || released) return;
        if (e.err.length() > 0 && mp == null) { setStatus("הסרטון לא נטען: " + e.err + "\nלחיצה לניסיון נוסף"); return; }
        if (e.size < 0) { setStatus("המחשב מוריד את הסרטון מגוגל…"); return; }
        if (mp == null) {
            if (Build.VERSION.SDK_INT >= 23 || e.complete()) maybeStart();
            else setStatus("טוען את הסרטון… " + e.percent() + "%");   // אנדרואיד ישן: מנגנים כשכל הקובץ הגיע
        } else if (!prepared) setStatus("טוען… " + e.percent() + "%");
        updateUi();
    }

    private void setStatus(String s) {
        status.setText(s);
        status.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateUi();
            h.postDelayed(this, 500);
        }
    };

    private void updateUi() {
        if (released) return;
        boolean playing = false;
        int pos = 0, dur = 0;
        if (mp != null && prepared) {
            try { playing = mp.isPlaying(); pos = mp.getCurrentPosition(); dur = mp.getDuration(); } catch (Exception ignored) { }
        }
        playIcon.setKind(playing ? Glyph.PAUSE : Glyph.PLAY);
        playBtn.setVisibility(playing ? View.GONE : View.VISIBLE);
        if (dur > 0 && !seeking) {
            seek.setMax(dur);
            seek.setProgress(pos);
            showTime(pos);
        }
        if (entry != null && entry.size > 0 && dur > 0) seek.setSecondaryProgress((int) (dur * (entry.contiguous() / (double) entry.size)));
        else if (localFile != null) seek.setSecondaryProgress(seek.getMax());
        // מצב הטעינה מהמחשב
        if (mp != null && prepared) {
            String s = "";
            if (entry != null && !entry.complete() && entry.size > 0) s = "נטען " + entry.percent() + "%";
            if (wantPlay && !playing && entry != null && !entry.complete() && pos > 0 && dur - pos > 500) s = "טוען… " + entry.percent() + "%";
            setStatus(s);
        }
    }

    private void showTime(int pos) {
        int dur = mp != null && prepared ? Math.max(0, safeDuration()) : 0;
        time.setText(VoiceView.fmt(pos) + (dur > 0 ? " / " + VoiceView.fmt(dur) : ""));
    }

    private int safeDuration() {
        try { return mp.getDuration(); } catch (Exception e) { return 0; }
    }

    private void save() {
        Msg m = null;
        if (gid != null) for (Msg x : Store.get(this).snapshot(gid)) if (x.id.equals(id)) m = x;
        if (m == null || m.del) { Toast.makeText(this, "ההודעה לא נמצאה", Toast.LENGTH_SHORT).show(); return; }
        Model.Chat c = Store.get(this).chat(gid);
        Saved.save(this, m, idx, c != null ? Store.get(this).title(c) : "");
    }

    private void confirmDelete() {
        Sheet s = Sheet.create(this, "למחוק מה\"שמורים\"?");
        s.text("הסרטון יימחק מהנגן. ההודעה בגוגל צ'אט לא משתנה.");
        s.item(Glyph.DELETE, "מחיקה", Th.RED, false, () -> {
            String sid = getIntent().getStringExtra("sid");
            for (Saved.Item it : Saved.list(this))
                if (it.id.equals(sid) && it.i == idx) { releasePlayer(); Saved.remove(this, it); }
            Toast.makeText(this, "נמחק", Toast.LENGTH_SHORT).show();
            finish();
        });
        s.item(-1, "ביטול", null);
        s.show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mp != null && prepared) try { if (mp.isPlaying()) { mp.pause(); } } catch (Exception ignored) { }
        updateUi();
    }

    @Override
    protected void onDestroy() {
        released = true;
        h.removeCallbacksAndMessages(null);
        if (Vid.listener == this) Vid.listener = null;
        if (entry != null) Vid.stop(entry);     // משחרר קריאה שמחכה לחלק מהמחשב, לפני שסוגרים את הנגן
        releasePlayer();
        super.onDestroy();
    }
}

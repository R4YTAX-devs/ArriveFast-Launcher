package com.kdt.mcgui;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.AttributeSet;
import android.view.View;

import java.io.*;
import java.net.URL;
import java.util.*;
import java.util.regex.Pattern;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.authenticator.accounts.Account;
import git.artdeell.mojo.authenticator.accounts.Accounts;

/** Key art background with an animated 3D player standing behind the chest. */
public class HeroView extends View {
    private static final float CAMERA = 120, PITCH = 9, DURATION = 2.6f;

    /** Background art and where the player stands on it, in art pixels */
    private static class Scene {
        final int art, table, tableTop, hi, lo, face, panelHi, panel;
        final float x, y, unit;
        Scene(int art, float x, float y, float unit, int table, int tableTop,
              int hi, int lo, int face, int panelHi, int panel) {
            this.art = art; this.x = x; this.y = y; this.unit = unit;
            this.table = table; this.tableTop = tableTop;
            this.hi = hi; this.lo = lo; this.face = face; this.panelHi = panelHi; this.panel = panel;
        }
    }

    private static final Scene[] SCENES = {
            new Scene(R.drawable.bg_home, 824, 566, 14.4f, 0, 0,
                    0xFF52C96B, 0xFF00632B, 0xFF008A3E, 0xFF6A5F7A, 0xF0453B56),
            new Scene(R.drawable.art_119, 576, 470, 12, 0xFF3B2A22, 0xFF5B4330,
                    0xFF3FC4BC, 0xFF0B4D52, 0xFF14777A, 0xFF3D6A8C, 0xF0122A44),
            new Scene(R.drawable.art_120, 768, 626, 16, 0xFFC98A3A, 0xFFE8B45A,
                    0xFFFF9CC8, 0xFF9C2F66, 0xFFD6498C, 0xFF9A6AB0, 0xF04A2A5E),
            new Scene(R.drawable.art_121, 800, 531, 14, 0xFF8A4630, 0xFF4FB39A,
                    0xFFF29A62, 0xFF8A3B1C, 0xFFC8602F, 0xFF4FB39A, 0xF0263F3D),
            new Scene(R.drawable.art_263, 520, 626, 16, 0xFF5A2A1A, 0xFF8A3A1E,
                    0xFFFFB04A, 0xFF8C2E12, 0xFFD2551C, 0xFF8A4438, 0xF0301414)
    };
    private static final String[] SERIES = {"1.19", "1.20", "1.21", "26.3"};

    public interface Listener {
        void onTransition(boolean running);
    }

    private final Paint mPaint = new Paint();
    private final Paint mSoft = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix mMatrix = new Matrix();
    private final ColorFilter[] mShades = new ColorFilter[32];
    private final Bitmap mChest, mSteve;
    private volatile Bitmap mSkin;
    private volatile String mSkinKey;
    private final List<Part> mParts = new ArrayList<>();
    private final long mStart = System.currentTimeMillis();
    private int mScene, mOldScene;
    private Bitmap mArt, mOldArt;
    private boolean mChosen, mRunning;
    private long mChanged;
    private Listener mListener;

    private static class Face {
        final float[] xy = new float[8];
        Rect uv;
        boolean mirror;
        int color, shade;
    }

    private static class Part {
        final List<Face> faces = new ArrayList<>();
        float depth;
    }

    public HeroView(Context context, AttributeSet attrs) {
        super(context, attrs);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        mArt = decode(R.drawable.bg_home);
        mChest = BitmapFactory.decodeResource(getResources(), R.drawable.hero_chest, options);
        mSteve = BitmapFactory.decodeResource(getResources(), R.drawable.skin_default, options);
        mSkin = mSteve;
        // Newer Android filters bitmaps by default, which blurs skin pixels
        mPaint.setFilterBitmap(false);
        for(int i = 0; i < mShades.length; i++) {
            float light = 0.5f + 0.6f * i / (mShades.length - 1);
            int mul = Color.rgb(clamp(255 * light), clamp(232 * light), clamp(218 * light));
            mShades[i] = new LightingColorFilter(mul, Color.rgb(clamp(34 * light), 12, 4));
        }
    }

    private Bitmap decode(int id) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        return BitmapFactory.decodeResource(getResources(), id, options);
    }

    public void setListener(Listener listener) {
        mListener = listener;
    }

    /** Picks the scene of a version series (1.21.11 counts as 1.21), falling into it if it changed */
    public void setVersion(String versionId) {
        int scene = 0;
        for(int i = 0; i < SERIES.length; i++) {
            // Loader versions such as 0.21.1 must not count as a game version
            String regex = "(?<![\\d.])" + SERIES[i].replace(".", "\\.") + "(?!\\d)";
            if(versionId != null && Pattern.compile(regex).matcher(versionId).find()) scene = i + 1;
        }
        boolean animate = mChosen && scene != mScene;
        mChosen = true;
        if(scene == mScene) return;
        mOldScene = mScene;
        mOldArt = mArt;
        mScene = scene;
        mArt = decode(SCENES[scene].art);
        if(animate) {
            mChanged = System.currentTimeMillis();
            mRunning = true;
            if(mListener != null) mListener.onTransition(true);
        } else paint(getRootView());
        invalidate();
    }

    public void skip() {
        mChanged = 0;
        invalidate();
    }

    private static Drawable layers(int hi, int lo, int face) {
        LayerDrawable drawable = new LayerDrawable(new Drawable[]{new ColorDrawable(0xFF111111),
                new ColorDrawable(hi), new ColorDrawable(lo), new ColorDrawable(face)});
        int p = Math.round(Resources.getSystem().getDisplayMetrics().density * 2);
        drawable.setLayerInset(1, p, p, p, p);
        drawable.setLayerInset(2, 2 * p, 2 * p, p, p);
        drawable.setLayerInset(3, 2 * p, 2 * p, 2 * p, p * 5 / 2);
        return drawable;
    }

    private static void style(View root, int id, int hi, int lo, int face) {
        View view = root.findViewById(id);
        if(view == null) return;
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, layers(lo, hi, face));
        states.addState(new int[0], layers(hi, lo, face));
        view.setBackground(states);
    }

    /** Colors the buttons to match the current art */
    public void paint(View root) {
        Scene scene = SCENES[mScene];
        style(root, R.id.play_button, scene.hi, scene.lo, scene.face);
        for(int id : new int[]{R.id.edit_profile_button, R.id.setting_button, R.id.account_spinner,
                R.id.custom_control_button, R.id.install_jar_button, R.id.share_logs_button,
                R.id.open_files_button, R.id.menu_settings_button}) {
            style(root, id, scene.panelHi, 0xFF15101C, scene.panel);
        }
    }

    private static int clamp(float value) {
        return Math.max(0, Math.min(255, (int) value));
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if(hasWindowFocus) loadSkin();
    }

    /** Order: skin.png chosen by the user, the account skin, the bundled Steve */
    private void loadSkin() {
        new Thread(() -> {
            try {
                Account account = Accounts.getCurrent();
                File custom = new File(Tools.DIR_GAME_HOME, "skin.png");
                boolean online = account != null && account.authType.skinUrl != null;
                String key = custom.exists() ? "file" + custom.lastModified()
                        : online ? account.username : "steve";
                if(key.equals(mSkinKey)) return;
                Bitmap skin = null;
                if(custom.exists()) skin = BitmapFactory.decodeFile(custom.getAbsolutePath());
                else if(online) {
                    try (InputStream in = new URL(String.format(account.authType.skinUrl, account.username)).openStream()) {
                        skin = BitmapFactory.decodeStream(in);
                    } catch (IOException ignored) {}
                }
                boolean loaded = skin != null && skin.getWidth() % 64 == 0;
                mSkin = loaded ? skin : mSteve;
                // A failed download is tried again the next time the window gets focus
                if(loaded || key.equals("steve")) mSkinKey = key;
                else mSkinKey = null;
                postInvalidate();
            } catch (Exception ignored) {
                // Keep the current skin
            }
        }).start();
    }

    /**
     * Adds a box. Center is relative to the pivot, rotations are in degrees.
     * u/v point into the skin layout; a negative u draws the box in a flat color.
     */
    private void box(Bitmap skin, float[] pivot, float[] center, float w, float h, float d,
                     float grow, float rx, float ry, float rz, int u, int v, boolean mirror, int color) {
        float x = w / 2 + grow, y = h / 2 + grow, z = d / 2 + grow;
        float[][] c = new float[8][];
        for(int i = 0; i < 8; i++) {
            float[] p = {center[0] + ((i & 1) == 0 ? -x : x), center[1] + ((i & 2) == 0 ? -y : y),
                    center[2] + ((i & 4) == 0 ? -z : z)};
            rotate(p, 1, 2, rx);
            rotate(p, 2, 0, ry);
            rotate(p, 0, 1, rz);
            for(int k = 0; k < 3; k++) p[k] += pivot[k];
            rotate(p, 2, 1, PITCH);
            c[i] = p;
        }
        Part part = new Part();
        for(float[] p : c) part.depth += p[2] / 8;
        int W = (int) w, H = (int) h, D = (int) d;
        // Corners: top left, top right, bottom right, bottom left
        int[][] corners = {{6, 7, 5, 4}, {2, 6, 4, 0}, {7, 3, 1, 5}, {3, 2, 0, 1}, {2, 3, 7, 6}, {4, 5, 1, 0}};
        int[][] uvs = {{D, D, W, H}, {0, D, D, H}, {D + W, D, D, H}, {2 * D + W, D, W, H}, {D, 0, W, D}, {D + W, 0, W, D}};
        for(int f = 0; f < 6; f++) {
            float[][] q = new float[4][];
            for(int i = 0; i < 4; i++) q[i] = c[corners[f][i]];
            Face face = new Face();
            float area = 0;
            for(int i = 0; i < 4; i++) {
                float scale = CAMERA / (CAMERA - q[i][2]);
                face.xy[2 * i] = q[i][0] * scale;
                face.xy[2 * i + 1] = -q[i][1] * scale;
            }
            for(int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                area += face.xy[2 * i] * face.xy[2 * j + 1] - face.xy[2 * j] * face.xy[2 * i + 1];
            }
            if(area <= 0) continue;
            float[] a = sub(q[1], q[0]), b = sub(q[3], q[0]);
            float nx = b[1] * a[2] - b[2] * a[1], ny = b[2] * a[0] - b[0] * a[2], nz = b[0] * a[1] - b[1] * a[0];
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            // Key light from the upper right, plus a rim from the sunset
            float light = Math.max(0, (0.35f * nx + 0.6f * ny + 0.72f * nz) / length);
            float rim = Math.max(0, 1 - Math.abs(nz / length)) * 0.25f;
            face.shade = Math.min(31, (int) ((light * 0.8f + rim) * 31));
            face.color = color;
            if(u >= 0) {
                int[] r = uvs[mirror && (f == 1 || f == 2) ? 3 - f : f];
                int k = skin.getWidth() / 64;
                face.uv = new Rect((u + r[0]) * k, (v + r[1]) * k, (u + r[0] + r[2]) * k, (v + r[1] + r[3]) * k);
                face.mirror = mirror;
                if(face.uv.bottom > skin.getHeight()) continue;
            }
            part.faces.add(face);
        }
        mParts.add(part);
    }

    private static void rotate(float[] p, int i, int j, float degrees) {
        double r = Math.toRadians(degrees);
        float cos = (float) Math.cos(r), sin = (float) Math.sin(r);
        float a = p[i], b = p[j];
        p[i] = a * cos - b * sin;
        p[j] = a * sin + b * cos;
    }

    private static float[] sub(float[] a, float[] b) {
        return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static void sort(List<Part> parts) {
        // Stable sort keeps each outer layer above the box it covers
        Collections.sort(parts, (a, b) -> Float.compare(Math.round(a.depth * 2), Math.round(b.depth * 2)));
    }

    private void buildBody(Bitmap skin, float t, float air) {
        mParts.clear();
        boolean modern = skin.getHeight() == skin.getWidth();
        float ground = 1 - air;
        float breathe = (float) Math.sin(t * 1.8f) * 0.18f;
        float yaw = 10 + (float) (Math.sin(t * 0.55f) * 16 + Math.sin(t * 0.23f) * 8) * ground;
        float pitch = 8 + (float) Math.sin(t * 0.8f) * 4 + 14 * air;
        float roll = (14 - 5 * (float) Math.sin(t * 0.4f)) * ground;
        float[] neck = {0, breathe, 0}, head = {0, 4, 0}, torso = {0, -6, 0}, leg = {0, -6, 0};

        float kick = (float) Math.sin(t * 13) * 40 * air;
        float[] rightHip = {-2, -11.7f, -2.9f * ground}, leftHip = {2, -11.7f, -2.9f * ground};
        box(skin, rightHip, leg, 4, 12, 4, 0, kick, 0, -8 * air, 0, 16, false, 0);
        box(skin, leftHip, leg, 4, 12, 4, 0, -kick, 0, 8 * air, modern ? 16 : 0, modern ? 48 : 16, !modern, 0);
        if(modern) {
            box(skin, rightHip, leg, 4, 12, 4, 0.25f, kick, 0, -8 * air, 0, 32, false, 0);
            box(skin, leftHip, leg, 4, 12, 4, 0.25f, -kick, 0, 8 * air, 0, 48, false, 0);
        }
        box(skin, neck, torso, 8, 12, 4, 0, 14 * ground, 10 * ground, 0, 16, 16, false, 0);
        if(modern) box(skin, neck, torso, 8, 12, 4, 0.25f, 14 * ground, 10 * ground, 0, 16, 32, false, 0);
        box(skin, neck, head, 8, 8, 8, 0, pitch, yaw, roll, 0, 0, false, 0);
        box(skin, neck, head, 8, 8, 8, 0.5f, pitch, yaw, roll, 32, 0, false, 0);
        sort(mParts);
    }

    private void buildArms(Bitmap skin, float t, float air) {
        mParts.clear();
        boolean modern = skin.getHeight() == skin.getWidth();
        int k = skin.getWidth() / 64;
        boolean slim = modern && Color.alpha(skin.getPixel(54 * k, 20 * k)) == 0;
        int arm = slim ? 3 : 4;
        float ground = 1 - air;
        float breathe = (float) Math.sin(t * 1.8f) * 0.18f;
        float swing = (float) Math.sin(t * 1.8f + 1) * 2;
        float wave = (float) Math.sin(t * 12) * 25;
        float rx = -62 * ground - 155 * air, ry = 24 * ground, rz = -8 * ground - 30 * air;
        float[] hang = {0, -4, 0};
        float[] right = {-4 - arm / 2f, -2 + breathe, 0};
        box(skin, right, hang, arm, 12, 4, 0, rx + swing + wave * air, ry, rz, 40, 16, false, 0);
        if(modern) box(skin, right, hang, arm, 12, 4, 0.25f, rx + swing + wave * air, ry, rz, 40, 32, false, 0);
        float[] left = {4 + arm / 2f, -2 + breathe, 0};
        box(skin, left, hang, arm, 12, 4, 0, rx - swing - wave * air, -ry, -rz, modern ? 32 : 40, modern ? 48 : 16, !modern, 0);
        if(modern) box(skin, left, hang, arm, 12, 4, 0.25f, rx - swing - wave * air, -ry, -rz, 48, 48, false, 0);
        sort(mParts);
    }

    private void buildTable(Bitmap skin, Scene scene) {
        mParts.clear();
        float[] base = {0, 0, 9};
        box(skin, base, new float[]{0, -17, 0}, 9, 15, 5, 0, 0, 0, 0, -1, 0, false, scene.table);
        box(skin, base, new float[]{0, -9, 0}, 14, 2, 8, 0, 0, 0, 0, -1, 0, false, scene.tableTop);
    }

    private void buildBook(Bitmap skin, float t) {
        mParts.clear();
        float[] book = {0, -7.4f + (float) Math.sin(t * 1.8f) * 0.18f, 9};
        box(skin, book, new float[]{-2.2f, 0, 0}, 4, 1, 5, 0, -18, 0, -14, -1, 0, false, 0xFFF3DFA2);
        box(skin, book, new float[]{2.2f, 0, 0}, 4, 1, 5, 0, -18, 0, 14, -1, 0, false, 0xFFF3DFA2);
    }

    private void drawPlayer(Canvas canvas, Bitmap skin) {
        for(Part part : mParts) for(Face face : part.faces) {
            if(face.uv == null) {
                Path path = new Path();
                path.moveTo(face.xy[0], face.xy[1]);
                for(int i = 2; i < 8; i += 2) path.lineTo(face.xy[i], face.xy[i + 1]);
                mPaint.setColorFilter(mShades[face.shade]);
                mPaint.setColor(face.color);
                canvas.drawPath(path, mPaint);
                continue;
            }
            float w = face.uv.width(), h = face.uv.height();
            float[] src = face.mirror ? new float[]{w, 0, 0, 0, 0, h, w, h} : new float[]{0, 0, w, 0, w, h, 0, h};
            mMatrix.setPolyToPoly(src, 0, face.xy, 0, 4);
            mPaint.setColor(Color.WHITE);
            mPaint.setColorFilter(mShades[face.shade]);
            canvas.save();
            canvas.concat(mMatrix);
            canvas.drawBitmap(skin, face.uv, new RectF(0, 0, w, h), mPaint);
            canvas.restore();
        }
    }

    /** Fills the view with the art. Returns left, top and scale */
    private float[] place(Bitmap art, float zoom, float drift) {
        float scale = Math.max(getWidth() / (float) art.getWidth(), getHeight() / (float) art.getHeight()) * zoom;
        return new float[]{(getWidth() - art.getWidth() * scale) * drift,
                (getHeight() - art.getHeight() * scale) * 0.6f, scale};
    }

    private void drawArt(Canvas canvas, Bitmap art, float[] at, float offsetY) {
        canvas.drawBitmap(art, null, new RectF(at[0], at[1] + offsetY,
                at[0] + art.getWidth() * at[2], at[1] + offsetY + art.getHeight() * at[2]), mSoft);
    }

    private void drawChest(Canvas canvas, float[] at, float offsetY) {
        canvas.drawBitmap(mChest, null, new RectF(at[0] + 723 * at[2], at[1] + offsetY + 652 * at[2],
                at[0] + 947 * at[2], at[1] + offsetY + 941 * at[2]), mSoft);
    }

    private static float range(float value, float from, float to) {
        return Math.max(0, Math.min(1, (value - from) / (to - from)));
    }

    private static float mix(float a, float b, float p) {
        return a + (b - a) * p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = System.currentTimeMillis();
        float t = (now - mStart) / 1000f;
        float time = mRunning ? (now - mChanged) / 1000f : DURATION;
        if(mRunning && time >= DURATION) {
            mRunning = false;
            mOldArt = null;
            post(() -> {
                paint(getRootView());
                if(mListener != null) mListener.onTransition(false);
            });
        }
        time = Math.min(time, DURATION);

        float zoom = 1.025f + 0.012f * (float) Math.sin(t * 0.25f);
        float drift = 0.5f + 0.3f * (float) Math.sin(t * 0.17f);
        Scene scene = SCENES[mScene];
        float[] at = place(mArt, zoom, drift);
        float x = at[0] + scene.x * at[2], y = at[1] + scene.y * at[2], unit = scene.unit * at[2];
        float air = 0, spin = 0, squash = 0, scroll = 1;

        if(mRunning) {
            Scene old = SCENES[mOldScene];
            float[] oldAt = place(mOldArt, zoom, drift);
            float oldX = oldAt[0] + old.x * oldAt[2], oldY = oldAt[1] + old.y * oldAt[2];
            float hop = range(time, 0, 0.4f), move = range(time, 0.4f, 1.5f), jump = range(time, 1.5f, 2.15f);
            scroll = move * move * (3 - 2 * move);
            float middle = getHeight() * 0.36f;
            if(time < 0.4f) {
                y = oldY - getHeight() * 0.2f * (float) Math.sin(hop * Math.PI / 2);
                x = oldX;
                unit = old.unit * oldAt[2];
            } else if(time < 1.5f) {
                y = mix(oldY - getHeight() * 0.2f, middle, scroll);
                x = mix(oldX, getWidth() / 2f, scroll);
                unit = mix(old.unit * oldAt[2], unit, scroll);
                spin = (float) Math.sin(move * Math.PI * 2) * 22;
            } else {
                float arc = (float) Math.sin(jump * Math.PI) * getHeight() * 0.14f;
                y = mix(middle, y, jump * jump) - arc;
                x = mix(getWidth() / 2f, x, jump);
            }
            air = time < 2.15f ? hop : 1 - range(time, 2.15f, 2.5f);
            squash = (float) Math.sin(range(time, 2.15f, 2.45f) * Math.PI) * 0.14f;
            float shift = -scroll * getHeight();
            drawArt(canvas, mOldArt, oldAt, shift);
            if(mOldScene == 0 && time >= 0.25f) drawChest(canvas, oldAt, shift);
            drawArt(canvas, mArt, at, shift + getHeight());
            if(mScene == 0 && time < 2.15f) drawChest(canvas, at, shift + getHeight());
        } else drawArt(canvas, mArt, at, 0);

        Bitmap skin = mSkin;
        float props = range(time, 2.15f, 2.55f);
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(spin);
        // Squash around the feet on landing
        canvas.scale(unit, unit);
        canvas.scale(1 + squash, 1 - squash, 0, 24);
        buildBody(skin, t, air);
        drawPlayer(canvas, skin);
        if(scene.table != 0 && props > 0) {
            canvas.save();
            canvas.scale(props, props, 0, 24);
            buildTable(skin, scene);
            drawPlayer(canvas, skin);
            canvas.restore();
        }
        buildArms(skin, t, air);
        drawPlayer(canvas, skin);
        if(props > 0) {
            canvas.save();
            canvas.scale(props, props, 0, -7.4f);
            buildBook(skin, t);
            drawPlayer(canvas, skin);
            canvas.restore();
        }
        canvas.restore();

        if(mScene == 0 && (!mRunning || time >= 2.15f)) drawChest(canvas, at, 0);
        if(mRunning && mOldScene == 0 && time < 0.25f) drawChest(canvas, place(mOldArt, zoom, drift), 0);

        // Falling petals
        mPaint.setColorFilter(null);
        float dp = getHeight() / 360f;
        for(int i = 0; i < 30; i++) {
            float px = (i * 263 % 1672 / 1672f * getWidth() + t * dp * (8 + i % 5 * 3)) % getWidth();
            float py = (i * 151 % 941 / 941f * getHeight() + t * dp * (12 + i % 7 * 4)) % getHeight();
            mPaint.setColor(i % 2 == 0 ? 0xB0FFD0A0 : 0x90FFC1DE);
            canvas.drawRect(px, py, px + dp * (2 + i % 3), py + dp * (2 + i % 2), mPaint);
        }

        mSoft.setShader(new LinearGradient(0, getHeight() * 0.68f, 0, getHeight(),
                0, 0xB0000000, Shader.TileMode.CLAMP));
        canvas.drawRect(0, getHeight() * 0.68f, getWidth(), getHeight(), mSoft);
        mSoft.setShader(null);

        if(isShown()) postInvalidateOnAnimation();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if(visibility == VISIBLE) invalidate();
    }
}

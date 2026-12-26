package com.kdt.mcgui;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.io.*;
import java.net.URL;
import java.util.*;
import java.util.zip.*;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.authenticator.accounts.Account;
import git.artdeell.mojo.authenticator.accounts.Accounts;

/** Key art background with an animated 3D player standing behind the chest. */
public class HeroView extends View {
    /* Positions below are in background image pixels */
    private static final float ART_W = 1672, ART_H = 941, NECK_X = 824, NECK_Y = 566, UNIT = 14.4f;
    private static final float CHEST_X = 723, CHEST_Y = 652, CAMERA = 120, PITCH = 9;

    private final Paint mPaint = new Paint();
    private final Paint mSoft = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix mMatrix = new Matrix();
    private final ColorFilter[] mShades = new ColorFilter[32];
    private final Bitmap mBackground, mChest;
    private volatile Bitmap mSkin;
    private volatile String mSkinKey;
    private final List<Part> mParts = new ArrayList<>();
    private float mLookX, mLookY, mTargetX, mTargetY;
    private boolean mTouching;
    private long mStart = System.currentTimeMillis();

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
        mBackground = BitmapFactory.decodeResource(getResources(), R.drawable.bg_home, options);
        mChest = BitmapFactory.decodeResource(getResources(), R.drawable.hero_chest, options);
        mSkin = BitmapFactory.decodeResource(getResources(), R.drawable.skin_default, options);
        for(int i = 0; i < mShades.length; i++) {
            float light = 0.5f + 0.6f * i / (mShades.length - 1);
            int mul = Color.rgb(clamp(255 * light), clamp(232 * light), clamp(218 * light));
            mShades[i] = new LightingColorFilter(mul, Color.rgb(clamp(34 * light), 12, 4));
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

    /** Order: skin.png chosen by the user, the account skin, Steve from a downloaded game, bundled skin */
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
                if(skin == null && online) {
                    try (InputStream in = new URL(String.format(account.authType.skinUrl, account.username)).openStream()) {
                        skin = BitmapFactory.decodeStream(in);
                    } catch (IOException ignored) {}
                }
                if(skin == null) skin = findSteve();
                if(skin == null || skin.getWidth() % 64 != 0) return;
                mSkin = skin;
                mSkinKey = key;
                postInvalidate();
            } catch (Exception ignored) {
                // Keep the current skin
            }
        }).start();
    }

    private Bitmap findSteve() {
        File[] versions = new File(String.valueOf(Tools.DIR_HOME_VERSION)).listFiles();
        if(versions == null) return null;
        for(File version : versions) {
            File jar = new File(version, version.getName() + ".jar");
            if(!jar.exists()) continue;
            try (ZipFile zip = new ZipFile(jar)) {
                ZipEntry entry = zip.getEntry("assets/minecraft/textures/entity/player/wide/steve.png");
                if(entry == null) entry = zip.getEntry("assets/minecraft/textures/entity/steve.png");
                if(entry == null) continue;
                try (InputStream in = zip.getInputStream(entry)) {
                    return BitmapFactory.decodeStream(in);
                }
            } catch (IOException ignored) {}
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        mTouching = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
        mTargetX = Math.max(-1, Math.min(1, event.getX() / getWidth() * 2 - 1));
        mTargetY = Math.max(-1, Math.min(1, event.getY() / getHeight() * 2 - 1));
        return true;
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
                float scale = CAMERA / (CAMERA - q[i][2]) * UNIT;
                face.xy[2 * i] = NECK_X + q[i][0] * scale;
                face.xy[2 * i + 1] = NECK_Y - q[i][1] * scale;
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

    private void buildPlayer(Bitmap skin, float t) {
        mParts.clear();
        boolean modern = skin.getHeight() == skin.getWidth();
        int k = skin.getWidth() / 64;
        boolean slim = modern && Color.alpha(skin.getPixel(54 * k, 20 * k)) == 0;
        int arm = slim ? 3 : 4;
        float breathe = (float) Math.sin(t * 1.8f) * 0.18f;
        float yaw = 10 + (float) (Math.sin(t * 0.55f) * 16 + Math.sin(t * 0.23f) * 8);
        float pitch = 8 + (float) Math.sin(t * 0.8f) * 4;
        float roll = 14 - 5 * (float) Math.sin(t * 0.4f);
        yaw += (mLookX * 35 - yaw) * Math.abs(mLookX);
        pitch += mLookY * 18;

        float[] neck = {0, breathe, 0};
        float[] head = {0, 4, 0};
        box(skin, neck, head, 8, 8, 8, 0, pitch, yaw, roll, 0, 0, false, 0);
        box(skin, neck, head, 8, 8, 8, 0.5f, pitch, yaw, roll, 32, 0, false, 0);

        float[] torso = {0, -6, 0};
        box(skin, neck, torso, 8, 12, 4, 0, 14, 10, 0, 16, 16, false, 0);
        if(modern) box(skin, neck, torso, 8, 12, 4, 0.25f, 14, 10, 0, 16, 32, false, 0);

        float swing = (float) Math.sin(t * 1.8f + 1) * 2;
        float[] hang = {0, -4, 0};
        float[] right = {-4 - arm / 2f, -2 + breathe, 0};
        box(skin, right, hang, arm, 12, 4, 0, -62 + swing, 24, -8, 40, 16, false, 0);
        if(modern) box(skin, right, hang, arm, 12, 4, 0.25f, -62 + swing, 24, -8, 40, 32, false, 0);
        float[] left = {4 + arm / 2f, -2 + breathe, 0};
        box(skin, left, hang, arm, 12, 4, 0, -62 - swing, -24, 8, modern ? 32 : 40, modern ? 48 : 16, !modern, 0);
        if(modern) box(skin, left, hang, arm, 12, 4, 0.25f, -62 - swing, -24, 8, 48, 48, false, 0);

        // Open book held between the hands
        float[] book = {0, -7.6f + breathe, 9};
        box(skin, book, new float[]{-2.2f, 0, 0}, 4, 1, 5, 0, -18, 0, -14, -1, 0, false, 0xFFF3DFA2);
        box(skin, book, new float[]{2.2f, 0, 0}, 4, 1, 5, 0, -18, 0, 14, -1, 0, false, 0xFFF3DFA2);
        // Stable sort keeps each outer layer above the box it covers
        Collections.sort(mParts, (a, b) -> Float.compare(Math.round(a.depth * 2), Math.round(b.depth * 2)));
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

    @Override
    protected void onDraw(Canvas canvas) {
        float t = (System.currentTimeMillis() - mStart) / 1000f;
        mLookX += ((mTouching ? mTargetX : 0) - mLookX) * 0.08f;
        mLookY += ((mTouching ? mTargetY : 0) - mLookY) * 0.08f;

        // Slow camera drift. Everything shares one transform so the player stays in place on the art.
        float zoom = 1.025f + 0.012f * (float) Math.sin(t * 0.25f);
        float scale = Math.max(getWidth() / ART_W, getHeight() / ART_H) * zoom;
        float left = (getWidth() - ART_W * scale) * (0.5f + 0.3f * (float) Math.sin(t * 0.17f));
        float top = (getHeight() - ART_H * scale) * 0.6f;
        canvas.save();
        canvas.translate(left, top);
        canvas.scale(scale, scale);

        canvas.drawBitmap(mBackground, null, new RectF(0, 0, ART_W, ART_H), mSoft);
        mSoft.setShader(new RadialGradient(837, 340, 170,
                Color.argb((int) (55 + 30 * Math.sin(t * 1.3f)), 255, 236, 170), 0, Shader.TileMode.CLAMP));
        canvas.drawCircle(837, 340, 170, mSoft);
        mSoft.setShader(null);

        Bitmap skin = mSkin;
        buildPlayer(skin, t);
        drawPlayer(canvas, skin);
        canvas.drawBitmap(mChest, CHEST_X, CHEST_Y, mSoft);

        // Falling petals
        mPaint.setColorFilter(null);
        for(int i = 0; i < 36; i++) {
            float x = (i * 263 % 1672 + t * (14 + i % 5 * 6) + (float) Math.sin(t + i) * 18) % ART_W;
            float y = (i * 151 % 941 + t * (24 + i % 7 * 7)) % ART_H;
            mPaint.setColor(i % 2 == 0 ? 0xD0FF8FC8 : 0xB0FFC1DE);
            canvas.drawRect(x, y, x + 5 + i % 3 * 2, y + 4 + i % 2 * 2, mPaint);
        }
        canvas.restore();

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

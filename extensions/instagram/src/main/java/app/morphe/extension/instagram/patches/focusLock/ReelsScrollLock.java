package app.morphe.extension.instagram.patches.focusLock;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings.Global;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsRestart;
import app.morphe.extension.instagram.utils.ActivityCallbacks;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/** A device-wide override, separate from both Focus Lock and the settings an import can replace. */
public final class ReelsScrollLock {
    static final int MAX_HOURS = 365 * 24;
    static final ReelsScrollLock OFF = new ReelsScrollLock();
    static final ReelsScrollLock UNREADABLE = new ReelsScrollLock();
    private static volatile ReelsScrollLock cached;
    private static boolean listening;
    private static long retryReleaseAt;

    private String owner;
    private boolean permanent;
    private long until;
    private boolean delay;
    private long turnOffAt;
    private byte[] salt;
    private byte[] verifier;
    private int failures;
    private long retryAt;

    private ReelsScrollLock() {}

    private ReelsScrollLock(ReelsScrollLock source) {
        owner = source.owner;
        permanent = source.permanent;
        until = source.until;
        delay = source.delay;
        turnOffAt = source.turnOffAt;
        salt = source.salt;
        verifier = source.verifier;
        failures = source.failures;
        retryAt = source.retryAt;
    }

    public static boolean isActive() {
        return current() != OFF;
    }

    boolean permanent() { return permanent; }
    boolean needsPasscode() { return verifier != null; }
    boolean delayed() { return delay; }
    boolean pending() { return turnOffAt != 0; }
    long timerLeft() { return remaining(until); }
    long delayLeft() { return remaining(turnOffAt); }
    long retryLeft() { return remaining(retryAt); }

    private static long remaining(long end) {
        return Math.max(0, end - SystemClock.elapsedRealtime());
    }

    private boolean expired() {
        if (this == OFF || this == UNREADABLE || permanent) return false;
        return pending() ? delayLeft() == 0 : !delay && !needsPasscode() && timerLeft() == 0;
    }

    static ReelsScrollLock current() {
        ReelsScrollLock lock = cached;
        if (lock != null && !lock.expired()) return lock;
        synchronized (AccountSettings.class) {
            Context context = Utils.getContext();
            if (context == null) return OFF;
            if (cached == null) cached = load(context);
            if (cached.expired() && SystemClock.elapsedRealtime() >= retryReleaseAt) {
                // A failed disk write must not trigger another commit on every scroll event.
                retryReleaseAt = SystemClock.elapsedRealtime() + 1_000;
                if (cached.release(!cached.pending())) retryReleaseAt = 0;
            }
            return cached;
        }
    }

    private static SharedPreferences settings() {
        return Utils.getContext().getSharedPreferences(Constants.SPOOKD_SETTINGS, Context.MODE_PRIVATE);
    }

    // Finish the switch write first. After a crash the same release is safe to repeat.
    private boolean release(boolean leaveOn) {
        try {
            SharedPreferences prefs = settings();
            if (AccountSettings.isLiveOwner(prefs, owner)
                    && !prefs.edit().putBoolean(Settings.DISABLE_REELS_SCROLLING.key, leaveOn).commit()) return false;
            Files.deleteIfExists(path(Utils.getContext()));
            cached = OFF;
            // Pagers created during the lock keep input disabled until Instagram restarts.
            String key = Settings.DISABLE_REELS_SCROLLING.key;
            if (!prefs.getBoolean(key, false) && !FocusLock.isForced(Settings.DISABLE_REELS_SCROLLING)) {
                SettingsRestart.markChanged(key, true, false);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.printException(() -> "Could not release Reels lock", e);
            return false;
        }
    }

    boolean canTighten(int hours, boolean addDelay, boolean addPasscode) {
        if (this == UNREADABLE || permanent || hours < 0 || hours > MAX_HOURS) return false;
        if (hours > 0) return TimeUnit.HOURS.toMillis(hours) > timerLeft();
        return (addDelay && !delay) || (addPasscode && !needsPasscode());
    }

    boolean tighten(int hours, boolean addDelay, char[] newPasscode) {
        if (!canTighten(hours, addDelay, newPasscode != null)) return false;
        ReelsScrollLock next = new ReelsScrollLock(this);
        if (newPasscode != null) {
            if (needsPasscode() || !validPasscode(newPasscode)) return false;
            next.salt = new byte[16];
            new SecureRandom().nextBytes(next.salt);
            next.verifier = next.derive(newPasscode);
            if (next.verifier == null) return false;
        }
        next.delay |= addDelay;
        next.turnOffAt = 0;
        if (hours > 0) next.until = SystemClock.elapsedRealtime() + TimeUnit.HOURS.toMillis(hours);
        return replace(next);
    }

    boolean lockPermanently() {
        if (this == UNREADABLE || permanent) return false;
        ReelsScrollLock next = new ReelsScrollLock();
        next.owner = owner;
        next.permanent = true;
        return replace(next);
    }

    boolean cancelRequest() {
        if (!pending()) return false;
        ReelsScrollLock next = new ReelsScrollLock(this);
        next.turnOffAt = 0;
        return replace(next);
    }

    enum Result { SAVED, REJECTED, FAILED }

    Result requestUnlock(char[] passcode) {
        if (this == OFF || this == UNREADABLE || permanent || pending() || timerLeft() > 0 || retryLeft() > 0) {
            return Result.REJECTED;
        }
        ReelsScrollLock attempt = this;
        if (needsPasscode()) {
            if (!validPasscode(passcode)) return Result.REJECTED;
            // Charge the attempt before verification so killing the app cannot reset the limit.
            attempt = new ReelsScrollLock(this);
            attempt.failures = Math.min(failures + 1, 8);
            int minutes = switch (attempt.failures) {
                case 5 -> 1;
                case 6 -> 5;
                case 7 -> 15;
                case 8 -> 60;
                default -> 0;
            };
            attempt.retryAt = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(minutes);
            if (!replace(attempt)) return Result.FAILED;
            byte[] submitted = derive(passcode);
            if (submitted == null) return Result.FAILED;
            if (!MessageDigest.isEqual(verifier, submitted)) return Result.REJECTED;
        }
        synchronized (AccountSettings.class) {
            if (current() != attempt) return Result.FAILED;
            if (!delay) return attempt.release(false) ? Result.SAVED : Result.FAILED;
            ReelsScrollLock next = new ReelsScrollLock(attempt);
            next.failures = 0;
            next.retryAt = 0;
            next.turnOffAt = SystemClock.elapsedRealtime() + FocusLock.COOLING_OFF_MS;
            return attempt.replace(next) ? Result.SAVED : Result.FAILED;
        }
    }

    private static boolean validPasscode(char[] code) {
        if (code == null || code.length != 4) return false;
        for (char digit : code) if (digit < '0' || digit > '9') return false;
        return true;
    }

    private byte[] derive(char[] code) {
        PBEKeySpec key = new PBEKeySpec(code, salt, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
        } catch (GeneralSecurityException e) {
            Logger.printException(() -> "Could not verify Reels passcode", e);
            return null;
        } finally {
            key.clearPassword();
        }
    }

    private boolean replace(ReelsScrollLock next) {
        synchronized (AccountSettings.class) {
            // A stale dialog or a slow passcode check must not replace a stricter lock.
            if (current() != this) return false;
            if (this == OFF) {
                SharedPreferences prefs = settings();
                if (!prefs.getBoolean(Settings.DISABLE_REELS_SCROLLING.key, false)) return false;
                next.owner = prefs.getString(AccountSettings.OWNER_KEY, "");
            }
            if (!next.save(Utils.getContext())) return false;
            cached = next;
            return true;
        }
    }

    private static Path path(Context context) {
        return context.getNoBackupFilesDir().toPath().resolve("spookd_reels_lock");
    }

    private static int boot(Context context) {
        try {
            return Global.getInt(context.getContentResolver(), Global.BOOT_COUNT, -1);
        } catch (SecurityException ignored) {
            return -1;
        }
    }

    private static ReelsScrollLock load(Context context) {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(path(context)))) {
            if (in.readInt() != 1) return UNREADABLE;
            int lastBoot = in.readInt();
            long checkpoint = in.readLong();
            ReelsScrollLock lock = new ReelsScrollLock();
            lock.owner = in.readUTF();
            lock.permanent = in.readBoolean();
            lock.until = in.readLong();
            lock.delay = in.readBoolean();
            lock.turnOffAt = in.readLong();
            if (in.readBoolean()) {
                lock.salt = new byte[16];
                lock.verifier = new byte[32];
                in.readFully(lock.salt);
                in.readFully(lock.verifier);
                lock.failures = in.readInt();
                lock.retryAt = in.readLong();
            }
            // After a reboot count only time since boot, never a wall-clock change.
            int currentBoot = boot(context);
            if ((currentBoot >= 0 && lastBoot >= 0 && currentBoot != lastBoot)
                    || SystemClock.elapsedRealtime() < checkpoint) {
                lock.until = Math.max(0, lock.until - checkpoint);
                if (lock.pending()) lock.turnOffAt = Math.max(1, lock.turnOffAt - checkpoint);
                lock.retryAt = Math.max(0, lock.retryAt - checkpoint);
            }
            if (!lock.expired() && lock.countingDown()) lock.save(context);
            return lock;
        } catch (NoSuchFileException absent) {
            return OFF;
        } catch (IOException | RuntimeException e) {
            Logger.printException(() -> "Could not read Reels lock", e);
            return UNREADABLE;
        }
    }

    private boolean countingDown() {
        return timerLeft() > 0 || pending() || retryLeft() > 0;
    }

    private boolean save(Context context) {
        try {
            if (!listening && countingDown() && context.getApplicationContext() instanceof Application app) {
                app.registerActivityLifecycleCallbacks(new ActivityCallbacks() {
                    @Override public void onActivityPaused(Activity activity) {
                        ReelsScrollLock lock = cached;
                        if (lock == null || !lock.countingDown()) return;
                        Utils.runOnBackgroundThread(() -> {
                            synchronized (AccountSettings.class) {
                                if (current() == lock) lock.save(app);
                            }
                        });
                    }
                });
                listening = true;
            }
            Path target = path(context);
            Path temp = Files.createTempFile(target.getParent(), "reels_lock_", ".tmp");
            try {
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                        Files.newOutputStream(temp, StandardOpenOption.WRITE, StandardOpenOption.SYNC)))) {
                    out.writeInt(1);
                    out.writeInt(boot(context));
                    out.writeLong(SystemClock.elapsedRealtime());
                    out.writeUTF(owner);
                    out.writeBoolean(permanent);
                    out.writeLong(until);
                    out.writeBoolean(delay);
                    out.writeLong(turnOffAt);
                    out.writeBoolean(needsPasscode());
                    if (needsPasscode()) {
                        out.write(salt);
                        out.write(verifier);
                        out.writeInt(failures);
                        out.writeLong(retryAt);
                    }
                }
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.printException(() -> "Could not save Reels lock", e);
            return false;
        }
    }
}

package dev.noiverre.cinder;

public final class HeartHudState {
    private static volatile int permanentHearts = 10;
    private static volatile int temporaryHearts;
    private static volatile int sleepProgress;
    private static volatile int lastSleepStatus;

    private HeartHudState() {}

    public static int getPermanentHearts() { return permanentHearts; }
    public static int getTemporaryHearts() { return temporaryHearts; }
    public static int getSleepProgress() { return sleepProgress; }
    public static int getLastSleepStatus() { return lastSleepStatus; }

    public static void update(int permanent, int temporary, int progress, int status) {
        permanentHearts = Math.max(0, Math.min(20, permanent));
        temporaryHearts = Math.max(0, Math.min(20, temporary));
        sleepProgress = Math.max(0, Math.min(2, progress));
        lastSleepStatus = Math.max(0, Math.min(4, status));
    }

    public static void clear() {
        update(10, 0, 0, 0);
    }
}

package com.griffenders.marmotte;

import com.mojang.logging.LogUtils;
import com.sun.management.HotSpotDiagnosticMXBean;
import net.minecraft.Util;
import org.slf4j.Logger;

import javax.management.JMException;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

final class Memory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MIN = "MinHeapFreeRatio";
    private static final String MAX = "MaxHeapFreeRatio";
    private static final long FIRST_RETRY = 2;
    private static final long LAST_RETRY = 60;

    private final HotSpotDiagnosticMXBean jvm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
    private final String normalMin = option(MIN);
    private final String normalMax = option(MAX);
    private final PageOut pageOut = PageOut.forThisSystem();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            task -> {
                var thread = new Thread(task, "Marmotte memory");
                thread.setDaemon(true);
                return thread;
            });

    private volatile boolean asleep;
    private boolean shrunk;
    private boolean slept;
    private boolean pagedOut;
    private long retryAt;
    private long retryMinutes;
    private volatile String lastResult = "none yet";
    private volatile long base;
    private long autoLimit;

    /** Runs a full garbage collection and returns the free part of the heap to the system. */
    void shrink() {
        asleep = true;
        run(() -> {
            long before = ProcessMemory.resident();
            shrinkHeap();
            report(before);
        });
    }

    /** Same as shrink, then moves what is left to the swap space each time the process grows past the limit. */
    void sleep(int configuredLimit) {
        asleep = true;
        run(() -> {
            long before = ProcessMemory.resident();
            if (slept && (Util.getMillis() < retryAt || before < limit(configuredLimit))) {
                return;
            }
            if (!slept) {
                shrinkHeap();
                autoLimit = ProcessMemory.resident() / 4;
            }
            slept = true;
            pushOut(limit(configuredLimit));
            report(before);
        });
    }

    private long limit(int configured) {
        return configured > 0 ? configured : autoLimit;
    }

    private void pushOut(long limitMb) {
        long before = ProcessMemory.resident();
        if (!pageOut.hasRoomFor(before)) {
            retryLater("Not enough free swap space for deep sleep");
            return;
        }
        pagedOut = true;
        pageOut.push(() -> !asleep);

        long after = ProcessMemory.resident();
        if (asleep && after > limitMb && after > before / 2) {
            retryLater("The system keeps the server in memory");
        } else {
            retryMinutes = 0;
        }
    }

    // Each attempt writes to the disk, so a system that never lets go must not be asked every 30 seconds
    private void retryLater(String reason) {
        retryMinutes = Math.max(FIRST_RETRY, Math.min(retryMinutes * 2, LAST_RETRY));
        retryAt = Util.getMillis() + retryMinutes * 60_000;
        LOGGER.info("{}, next try in {} min", reason, retryMinutes);
    }

    void wake() {
        asleep = false;
        worker.execute(() -> {
            slept = false;
            retryAt = 0;
            retryMinutes = 0;
            if (shrunk) {
                jvm.setVMOption(MAX, normalMax);
                jvm.setVMOption(MIN, normalMin);
                shrunk = false;
            }
            if (pagedOut) {
                pagedOut = false;
                pageOut.pull(() -> asleep);
            }
        });
    }

    /** Heap needed by the mods and the world without players, in MB. 0 until it has been measured. */
    long base() {
        return base;
    }

    void measureBase() {
        worker.execute(() -> {
            System.gc();
            base = usedHeap();
        });
    }

    private static long usedHeap() {
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() >> 20;
    }

    String lastResult() {
        return lastResult;
    }

    List<String> problems() {
        List<String> problems = new ArrayList<>();
        long min = Long.parseLong(option("MinHeapSize"));
        long max = Long.parseLong(option("MaxHeapSize"));
        if (min > max / 2) {
            problems.add("-Xms is close to -Xmx (" + (min >> 20) + " / " + (max >> 20)
                    + " MB): the heap cannot shrink below -Xms, lower it to 1G");
        }
        if (Boolean.parseBoolean(option("DisableExplicitGC"))) {
            problems.add("-XX:+DisableExplicitGC blocks the cleanup, remove it");
        }
        if (!Boolean.parseBoolean(option("UseG1GC"))) {
            problems.add("Only the G1 garbage collector was tested (-XX:+UseG1GC)");
        }
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long unusedHeap = (heap.getCommitted() - heap.getUsed()) >> 20;
        if (!pageOut.hasRoomFor(ProcessMemory.resident() - unusedHeap)) {
            problems.add("Not enough free swap space for deep sleep");
        }
        return problems;
    }

    private void run(Runnable task) {
        worker.execute(() -> {
            // a player may have joined while this was waiting
            if (!asleep) {
                return;
            }
            try {
                task.run();
            } catch (RuntimeException | LinkageError e) {
                LOGGER.error("Could not release memory", e);
            }
        });
    }

    private void shrinkHeap() {
        // the JVM rejects a minimum above the maximum, so the order matters both ways
        jvm.setVMOption(MIN, "5");
        jvm.setVMOption(MAX, "15");
        shrunk = true;
        System.gc();
        base = usedHeap();
        trimNative();
        waitForRelease();
    }

    // G1 hands the memory back in the background, for a few seconds after the collection
    private void waitForRelease() {
        long last = ProcessMemory.resident();
        int stable = 0;
        for (int second = 0; second < 15 && stable < 2 && asleep; second++) {
            LockSupport.parkNanos(TimeUnit.SECONDS.toNanos(1));
            long now = ProcessMemory.resident();
            stable = last - now < 16 ? stable + 1 : 0;
            last = now;
        }
    }

    private void report(long before) {
        lastResult = before + " MB -> " + ProcessMemory.resident() + " MB";
        LOGGER.info("Memory: {}", lastResult);
    }

    // glibc only, the operation does not exist on other systems
    private static void trimNative() {
        try {
            var server = ManagementFactory.getPlatformMBeanServer();
            var name = new ObjectName("com.sun.management:type=DiagnosticCommand");
            for (var operation : server.getMBeanInfo(name).getOperations()) {
                if (operation.getName().equals("systemTrimNativeHeap")) {
                    server.invoke(name, operation.getName(), null, null);
                }
            }
        } catch (JMException e) {
            LOGGER.warn("Could not trim native memory", e);
        }
    }

    private String option(String name) {
        return jvm.getVMOption(name).getValue();
    }
}

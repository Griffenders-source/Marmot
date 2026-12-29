package com.griffenders.marmot;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

final class LinuxPageOut implements PageOut {
    private static final int MADV_WILLNEED = 3;
    private static final int MADV_PAGEOUT = 21;
    private static final int MADV_POPULATE_READ = 22;
    private static final int PAGE = 4096;
    private static final long SLICE = 16L << 20;
    private static final int BATCH = 32;
    private static final int ATTEMPTS = 3;
    private static final Path CGROUPS = Path.of("/sys/fs/cgroup");
    private static final Path MEMINFO = Path.of("/proc/meminfo");

    // Errors are ignored: a region can disappear while we walk the list, and some do not accept the advice
    private interface LibC extends Library {
        LibC INSTANCE = Native.load("c", LibC.class);

        int madvise(Pointer address, NativeLong length, int advice);

        int mincore(Pointer address, NativeLong length, byte[] pages);
    }

    private record Swap(long free, long total) {
    }

    private record Slice(long start, long length) {
        void advise(int advice) {
            LibC.INSTANCE.madvise(new Pointer(start), new NativeLong(length), advice);
        }

        boolean mostlyOut() {
            byte[] pages = new byte[(int) (length / PAGE)];
            LibC.INSTANCE.mincore(new Pointer(start), new NativeLong(length), pages);
            int inRam = 0;
            for (byte page : pages) {
                inRam += page & 1;
            }
            // the rest belongs to threads that are still running, chasing it would take forever
            return inRam <= pages.length / 4;
        }
    }

    @Override
    public boolean hasRoomFor(long megabytes) {
        long reusable = reusable();
        return swaps().stream().allMatch(swap -> swap.free + reusable > megabytes + 256);
    }

    // Pages read back since the last sleep keep their place in the swap, and go back to it without taking more.
    // The ones still in VmSwap are cached but not mapped, so they are not part of what is about to move
    private static long reusable() {
        Path stat = cgroup().resolve("memory.stat");
        long cached = Files.isReadable(stat)
                ? ProcessMemory.field(stat, "swapcached ") >> 10 // in bytes, unlike meminfo
                : ProcessMemory.field(MEMINFO, "SwapCached:");
        return Math.max(0, cached - ProcessMemory.field(Path.of("/proc/self/status"), "VmSwap:"));
    }

    private static Path cgroup() {
        try (var lines = Files.lines(Path.of("/proc/self/cgroup"))) {
            return CGROUPS.resolve(lines.filter(line -> line.startsWith("0::"))
                    .map(line -> line.substring(4))
                    .findFirst()
                    .orElse(""));
        } catch (IOException e) {
            return CGROUPS;
        }
    }

    // Inside a container, meminfo describes the whole machine. The real allowance is in the cgroup or one of its parents
    private static List<Swap> swaps() {
        List<Swap> swaps = new ArrayList<>();
        swaps.add(new Swap(ProcessMemory.field(MEMINFO, "SwapFree:"), ProcessMemory.field(MEMINFO, "SwapTotal:")));
        try {
            for (Path dir = cgroup(); dir != null && dir.startsWith(CGROUPS); dir = dir.getParent()) {
                Path max = dir.resolve("memory.swap.max");
                if (!Files.isReadable(max)) {
                    continue;
                }
                String limit = Files.readString(max).strip();
                if (!limit.equals("max")) {
                    long total = Long.parseLong(limit) >> 20;
                    long used = Long.parseLong(Files.readString(dir.resolve("memory.swap.current")).strip()) >> 20;
                    swaps.add(new Swap(total - used, total));
                }
            }
        } catch (IOException e) {
            return swaps;
        }
        return swaps;
    }

    /*
     * Linux keeps the pages it has just written in RAM until something else needs the room. Once they are
     * clean, mapping them again and asking a second time frees them right away. This only works while less
     * than half of the swap is used, hence the small batches: each one is really gone before the next.
     */
    @Override
    public void push(BooleanSupplier cancelled) {
        List<Slice> slices = slices();
        for (int from = 0; from < slices.size(); from += BATCH) {
            List<Slice> batch = new ArrayList<>(slices.subList(from, Math.min(from + BATCH, slices.size())));
            batch.forEach(slice -> slice.advise(MADV_PAGEOUT));

            for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                batch.removeIf(Slice::mostlyOut);
                if (batch.isEmpty() || cancelled.getAsBoolean() || swapHalfFull()) {
                    break;
                }
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(50L * attempt));
                for (Slice slice : batch) {
                    slice.advise(MADV_POPULATE_READ);
                    slice.advise(MADV_PAGEOUT);
                }
            }
            if (cancelled.getAsBoolean()) {
                return;
            }
        }
    }

    @Override
    public void pull(BooleanSupplier cancelled) {
        for (Slice slice : slices()) {
            if (cancelled.getAsBoolean()) {
                return;
            }
            slice.advise(MADV_WILLNEED);
        }
    }

    private static boolean swapHalfFull() {
        return swaps().stream().anyMatch(swap -> swap.free * 2 < swap.total);
    }

    private static List<Slice> slices() {
        List<Slice> slices = new ArrayList<>();
        for (String line : maps()) {
            String[] columns = line.split("\\s+");
            if (!columns[1].startsWith("rw")) {
                continue;
            }
            int dash = columns[0].indexOf('-');
            long start = Long.parseUnsignedLong(columns[0], 0, dash, 16);
            long end = Long.parseUnsignedLong(columns[0], dash + 1, columns[0].length(), 16);
            for (long at = start; at < end; at += SLICE) {
                slices.add(new Slice(at, Math.min(SLICE, end - at)));
            }
        }
        return slices;
    }

    private static List<String> maps() {
        try {
            return Files.readAllLines(Path.of("/proc/self/maps"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

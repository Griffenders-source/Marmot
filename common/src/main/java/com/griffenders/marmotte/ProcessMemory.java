package com.griffenders.marmotte;

import com.sun.jna.Platform;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;

final class ProcessMemory {
    /** Physical memory used by the server in MB, or the size of the heap where the system cannot tell. */
    static long resident() {
        if (Platform.isLinux()) {
            return field(Path.of("/proc/self/status"), "VmRSS:");
        }
        if (Platform.isWindows()) {
            return WindowsPageOut.workingSet() >> 20;
        }
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getCommitted() >> 20;
    }

    static long field(Path file, String name) {
        try (var lines = Files.lines(file)) {
            return lines.filter(line -> line.startsWith(name))
                    .mapToLong(line -> Long.parseLong(line.replaceAll("\\D", "")) >> 10)
                    .findFirst()
                    .orElse(0);
        } catch (IOException e) {
            return 0;
        }
    }

    private ProcessMemory() {
    }
}

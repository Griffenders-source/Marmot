package com.griffenders.marmotte;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.win32.StdCallLibrary;

import java.util.function.BooleanSupplier;

final class WindowsPageOut implements PageOut {
    private interface Psapi extends StdCallLibrary {
        Psapi INSTANCE = Native.load("psapi", Psapi.class);

        boolean EmptyWorkingSet(HANDLE process);

        boolean GetProcessMemoryInfo(HANDLE process, Pointer counters, int size);
    }

    static long workingSet() {
        // PROCESS_MEMORY_COUNTERS on 64-bit Windows: 72 bytes, WorkingSetSize at 16
        try (var counters = new Memory(72)) {
            counters.clear();
            counters.setInt(0, 72);
            Psapi.INSTANCE.GetProcessMemoryInfo(Kernel32.INSTANCE.GetCurrentProcess(), counters, 72);
            return counters.getLong(16);
        }
    }

    // private memory is already counted against the page file when it is reserved
    @Override
    public boolean hasRoomFor(long megabytes) {
        return true;
    }

    @Override
    public void push(BooleanSupplier cancelled) {
        Psapi.INSTANCE.EmptyWorkingSet(Kernel32.INSTANCE.GetCurrentProcess());
    }

    @Override
    public void pull(BooleanSupplier cancelled) {
    }
}

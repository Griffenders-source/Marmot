package com.griffenders.marmotte;

import com.sun.jna.Platform;

import java.util.function.BooleanSupplier;

interface PageOut {
    boolean hasRoomFor(long megabytes);

    void push(BooleanSupplier cancelled);

    void pull(BooleanSupplier cancelled);

    static PageOut forThisSystem() {
        if (Platform.isLinux() && Platform.is64Bit()) {
            return new LinuxPageOut();
        }
        return Platform.isWindows() ? new WindowsPageOut() : new Unsupported();
    }

    class Unsupported implements PageOut {
        @Override
        public boolean hasRoomFor(long megabytes) {
            return false;
        }

        @Override
        public void push(BooleanSupplier cancelled) {
        }

        @Override
        public void pull(BooleanSupplier cancelled) {
        }
    }
}

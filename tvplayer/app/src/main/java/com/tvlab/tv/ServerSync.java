package com.tvlab.tv;

/** Main-thread state for a TVLab server session. Worker threads only check request identity. */
final class ServerSync {
    private volatile int request;
    private String appliedRevision = "";
    private boolean loading;
    private boolean epgPending;

    void reset() {
        request++;
        loading = false;
        epgPending = false;
        appliedRevision = "";
    }

    int begin(boolean channels) {
        if (!channels && loading) {
            epgPending = true;
            return 0;
        }
        loading = true;
        epgPending = false;
        return ++request;
    }

    boolean loading() { return loading; }

    int requestId() { return request; }

    boolean current(int id) {
        return request == id;
    }

    boolean needsChannels(String revision) {
        return !loading && !revision.isEmpty() && !revision.equals(appliedRevision);
    }

    void applied(int id, String revision) {
        if (current(id)) appliedRevision = revision;
    }

    boolean finish(int id) {
        if (!current(id)) return false;
        loading = false;
        return epgPending;
    }
}

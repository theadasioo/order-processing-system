package pl.mateusz.orderprocessing.outbox;

public enum OutboxEventStatus {
    NEW,
    SENT,
    FAILED
}

package com.morningstar.events.domain;

public final class Enums {
    private Enums() {}

    public enum Role { ADMIN, ORGANISATEUR, CLIENT }
    public enum Category { CONCERT, FESTIVAL, CONFERENCE, SOIREE, SPORT, FORMATION, AUTRE }
    public enum EventStatus { PENDING, APPROVED, REJECTED, CANCELLED }
    public enum TicketKind { VIP, STANDARD, PREMIUM, EARLY_BIRD, CUSTOM }
    public enum OrderStatus { PENDING, AWAITING_CONFIRMATION, PAID, FAILED, EXPIRED, REFUNDED, REFUND_REQUIRED }
    public enum PaymentProvider { DIRECT, WAVE, ORANGE_MONEY, CARD, MOCK, FREE }
    public enum TicketStatus { VALID, USED, CANCELLED }
    public enum ScanResult { VALID_ENTRY, ALREADY_USED, INVALID, WRONG_EVENT, CANCELLED }
    public enum ScanMethod { QR, MANUAL }
    public enum ReportStatus { OPEN, RESOLVED }
}

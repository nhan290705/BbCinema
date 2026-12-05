package com.example.bbcinema.enums;

/** REFUNDED: the order was paid, then cancelled with money given back; its tickets are void and its seats resold. */
public enum PaymentStatus { PENDING, PAID, EXPIRED, FAILED, REFUNDED }

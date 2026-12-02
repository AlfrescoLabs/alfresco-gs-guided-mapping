package dev.guidedmapping.ai;

/** One earlier chat turn; {@code role} is {@code user} or {@code assistant}. */
public record ChatTurn(String role, String text) {}

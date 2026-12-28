package com.solocrew.crewcast.tv;

/** A TV that is asking to be let in. The same {@code code} shows on the TV, so the owner can tell it is theirs. */
public record PairingRequest(String requestId, String tvName, String code) {
}

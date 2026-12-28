package com.solocrew.crewcast.tv;

/** Called on a server thread. */
public interface PairingListener {

    void onPairingRequest(PairingRequest request);

    /** The request was answered, cancelled on the TV, or ran out of time. */
    void onPairingEnded(String requestId);
}

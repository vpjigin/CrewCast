package com.solocrew.crewcast.facade;

import com.solocrew.crewcast.tv.PairingRequest;

import java.util.List;

public interface SharingUiListener {

    default void onServerReady(int port) {
    }

    default void onSharingChanged(boolean active) {
    }

    default void onTunnelStateChanged(TunnelState state, String detail) {
    }

    default void onTunnelDownloadProgress(int percent, String message) {
    }

    default void onFfmpegDownloadProgress(int percent, String message) {
    }

    default void onFfmpegDownloadFinished(boolean success, String message) {
    }

    default void onTunnelUrl(String url) {
    }

    default void onTunnelError(String message, boolean retryable) {
    }

    default void onTunnelError(String message, boolean retryable, com.solocrew.crewcast.net.DownloadFailureDetails details) {
        onTunnelError(message, retryable);
    }

    default void onViewersChanged(List<ViewerView> viewers) {
    }

    default void onCompatPrepChanged() {
    }

    default void onTvPairingRequest(PairingRequest request) {
    }

    /** The request was answered, cancelled on the TV, or ran out of time. */
    default void onTvPairingEnded(String requestId) {
    }
}

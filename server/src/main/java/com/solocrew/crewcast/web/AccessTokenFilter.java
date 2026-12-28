package com.solocrew.crewcast.web;

import com.solocrew.crewcast.access.AccessSession;
import com.solocrew.crewcast.access.ClientIpResolver;
import com.solocrew.crewcast.access.LanAddressChecker;
import com.solocrew.crewcast.access.SharingState;
import com.solocrew.crewcast.settings.SettingsStore;
import com.solocrew.crewcast.tv.PairedTvStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.regex.Pattern;

public class AccessTokenFilter extends OncePerRequestFilter {

    static final String TV_HEADER = "X-Crewcast-TV";
    private static final String BEARER = "Bearer ";
    private static final Pattern PAIRING_PATHS = Pattern.compile("/api/tv/(info|pair|pair/[0-9a-f]{32})");

    private final AccessSession accessSession;
    private final SettingsStore settingsStore;
    private final SharingState sharingState;
    private final PairedTvStore pairedTvStore;

    public AccessTokenFilter(AccessSession accessSession, SettingsStore settingsStore, SharingState sharingState,
                             PairedTvStore pairedTvStore) {
        this.accessSession = accessSession;
        this.settingsStore = settingsStore;
        this.sharingState = sharingState;
        this.pairedTvStore = pairedTvStore;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        if (!sharingState.isSharingActive()) {
            AccessDenialLogger.log503SharingOff(request);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Sharing is off");
            return;
        }

        if (isHomeNetworkRequest(request) && (isPairingRequest(request) || isPairedTv(request))) {
            filterChain.doFilter(request, response);
            return;
        }

        var settings = settingsStore.getSettings();
        String queryToken = trimToken(request.getParameter(AccessSession.QUERY_PARAM));
        String cookieToken = trimToken(cookieValue(request));

        if (accessSession.matches(queryToken) || accessSession.matches(cookieToken)) {
            setAccessCookie(request, response);
            filterChain.doFilter(request, response);
            return;
        }

        if (!settings.isRequirePrivateKey()) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = ClientIpResolver.clientIp(request);
        boolean tunnel = ClientIpResolver.isTunnelRequest(request);
        if (settings.isAllowSameWifiAccess() && LanAddressChecker.isPrivateLanAddress(clientIp) && !tunnel) {
            filterChain.doFilter(request, response);
            return;
        }

        AccessDenialLogger.Reason reason = classifyDenial(queryToken, cookieToken, settings.isAllowSameWifiAccess(), clientIp, tunnel);
        AccessDenialLogger.log403(reason, request);
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
    }

    private static boolean isHomeNetworkRequest(HttpServletRequest request) {
        return !ClientIpResolver.isTunnelRequest(request)
                && LanAddressChecker.isPrivateLanAddress(ClientIpResolver.clientIp(request));
    }

    /**
     * What a TV may use before it is paired. The header keeps web pages out: a browser won't send it to
     * another site without asking first, and Crewcast never agrees to that.
     */
    private static boolean isPairingRequest(HttpServletRequest request) {
        return "1".equals(request.getHeader(TV_HEADER))
                && PAIRING_PATHS.matcher(request.getRequestURI()).matches();
    }

    private boolean isPairedTv(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        return authorization != null
                && authorization.startsWith(BEARER)
                && pairedTvStore.findByToken(authorization.substring(BEARER.length()).trim()).isPresent();
    }

    private static AccessDenialLogger.Reason classifyDenial(String queryToken, String cookieToken,
                                                            boolean allowSameWifi, String clientIp, boolean tunnel) {
        boolean anyToken = (queryToken != null && !queryToken.isBlank()) || (cookieToken != null && !cookieToken.isBlank());
        if (!anyToken) {
            if (!allowSameWifi && LanAddressChecker.isPrivateLanAddress(clientIp) && !tunnel) {
                return AccessDenialLogger.Reason.LAN_ONLY;
            }
            return AccessDenialLogger.Reason.MISSING_TOKEN;
        }
        return AccessDenialLogger.Reason.WRONG_TOKEN;
    }

    private void setAccessCookie(HttpServletRequest request, HttpServletResponse response) {
        boolean secure = request.isSecure()
                || ClientIpResolver.isTunnelRequest(request)
                || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
        ResponseCookie cookie = ResponseCookie.from(AccessSession.COOKIE_NAME, accessSession.getToken())
                .httpOnly(true)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ofDays(7))
                .secure(secure)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private static String trimToken(String value) {
        return value != null ? value.trim() : null;
    }

    private static String cookieValue(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (AccessSession.COOKIE_NAME.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }
}

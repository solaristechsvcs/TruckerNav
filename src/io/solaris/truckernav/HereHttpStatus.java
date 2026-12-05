package io.solaris.truckernav;

final class HereHttpStatus {
    private HereHttpStatus() {}

    static String message(String stage, int status, String correlationId) {
        String detail;
        switch (status) {
            case 400: detail = "HERE rejected the request."; break;
            case 401:
            case 403: detail = "Check that your API key has access to this HERE service."; break;
            case 429: detail = "HERE's rate limit was reached. Try again later."; break;
            default:
                detail = status >= 500 ? "HERE is having trouble. Try again later." : "HERE did not complete the request.";
        }
        String reference = correlationId != null
                && correlationId.matches("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")
                ? " HERE reference: " + correlationId + "." : "";
        return stage + " failed (HTTP " + status + "). " + detail + reference;
    }
}

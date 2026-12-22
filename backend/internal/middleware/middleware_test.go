package middleware

import (
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestClientIP_TrustedProxies(t *testing.T) {
	t.Cleanup(func() { SetTrustedProxies(nil) })

	SetTrustedProxies(nil)
	req := httptest.NewRequest(http.MethodGet, "/", nil)
	req.RemoteAddr = "203.0.113.10:41234"
	req.Header.Set("X-Forwarded-For", "198.51.100.5")
	if got := ClientIP(req); got != "203.0.113.10" {
		t.Fatalf("untrusted peer XFF must be ignored, got %q", got)
	}

	SetTrustedProxies([]string{"10.0.0.0/8", "172.16.0.1"})
	proxied := httptest.NewRequest(http.MethodGet, "/", nil)
	proxied.RemoteAddr = "10.1.2.3:8080"
	proxied.Header.Set("X-Forwarded-For", "198.51.100.99, 203.0.113.42, 172.16.0.1")
	if got := ClientIP(proxied); got != "203.0.113.42" {
		t.Fatalf("expected right-to-left first untrusted hop 203.0.113.42, got %q", got)
	}

	spoofedBad := httptest.NewRequest(http.MethodGet, "/", nil)
	spoofedBad.RemoteAddr = "10.1.2.3:8080"
	spoofedBad.Header.Set("X-Forwarded-For", "invalid-ip")
	if got := ClientIP(spoofedBad); got != "10.1.2.3" {
		t.Fatalf("expected fallback to RemoteAddr on invalid XFF, got %q", got)
	}
}


// CareerPilot Backend Configuration
(function () {

    // ===================== ENVIRONMENT =====================

    const hostname = window.location.hostname;

    const isLocal =
        hostname === "localhost" ||
        hostname === "127.0.0.1";

    const LIVE_CLOUD_URL =
        "https://interdental-farcically-bernardina.ngrok-free.dev";

    // Use the same hostname for frontend and backend locally.
    const localBackend =
        hostname === "127.0.0.1"
            ? "http://127.0.0.1:8089"
            : "http://localhost:8089";

    const savedUrl = localStorage.getItem(
        "CAREERPILOT_BACKEND_URL"
    );

    const activeBackend = (
        savedUrl || (isLocal ? localBackend : LIVE_CLOUD_URL)
    ).replace(/\/+$/, "");

    // ===================== API URLS =====================

    window.CAREERPILOT_BACKEND = activeBackend;

    window.API_BASE = `${activeBackend}/api/students`;
    window.AUTH_BASE = `${activeBackend}/api/auth`;
    window.PREP_BASE = `${activeBackend}/api/prep/topics`;
    window.CONTEST_BASE = `${activeBackend}/api/contests`;

    console.log(
        `[CareerPilot] Active Backend URL: ${activeBackend} (isLocal: ${isLocal})`
    );

    // ===================== ORIGINAL FETCH =====================

    const originalFetch = window.fetch.bind(window);

    // ===================== CSRF COOKIE =====================

    function getCsrfCookie() {

        const cookies = document.cookie.split(";");

        for (let cookie of cookies) {

            cookie = cookie.trim();

            if (cookie.startsWith("XSRF-TOKEN=")) {

                return decodeURIComponent(
                    cookie.substring("XSRF-TOKEN=".length)
                );
            }
        }

        return null;
    }

    // ===================== GET CSRF TOKEN =====================

    window.getCareerPilotCsrfToken = async function () {

        const response = await originalFetch(
            `${activeBackend}/api/csrf`,
            {
                method: "GET",
                credentials: "include",
                cache: "no-store"
            }
        );

        if (!response.ok) {

            throw new Error(
                `Unable to obtain CSRF token. Status: ${response.status}`
            );
        }

        // Read response to ensure the endpoint returned successfully.
        await response.json();

        const token = getCsrfCookie();

        if (!token) {

            throw new Error(
                "CSRF cookie was not found. Check the backend cookie settings and browser cookies."
            );
        }

        return token;
    };

    // ===================== FETCH INTERCEPTOR =====================

    window.fetch = async function (resource, init = {}) {

        let url =
            typeof resource === "string"
                ? resource
                : resource.url;

        // Replace hardcoded local backend URLs.
        if (url.includes("localhost:8089")) {

            url = url.replace(
                "http://localhost:8089",
                activeBackend
            );

        } else if (url.startsWith("/api/")) {

            url = `${activeBackend}${url}`;
        }

        const requestMethod = (
            init.method ||
            (typeof resource !== "string" ? resource.method : "GET") ||
            "GET"
        ).toUpperCase();

        // Preserve existing request options.
        const options = {
            ...(typeof resource !== "string" ? resource : {}),
            ...init,
            credentials: "include"
        };

        // Preserve existing headers.
        const headers = new Headers(
            typeof resource !== "string"
                ? resource.headers
                : undefined
        );

        new Headers(init.headers || {}).forEach((value, key) => {
            headers.set(key, value);
        });

        // Add CSRF token to state-changing requests.
        if (
            ["POST", "PUT", "PATCH", "DELETE"].includes(requestMethod)
        ) {

            const token = await window.getCareerPilotCsrfToken();

            headers.set("X-XSRF-TOKEN", token);
        }

        // Add ngrok header only for deployed backend.
        if (!isLocal) {

            headers.set(
                "ngrok-skip-browser-warning",
                "true"
            );
        }

        options.headers = headers;

        return originalFetch(url, options);
    };

    // ===================== CHANGE BACKEND URL =====================

    window.setCareerPilotBackend = function (newUrl) {

        if (!newUrl) {

            localStorage.removeItem(
                "CAREERPILOT_BACKEND_URL"
            );

        } else {

            localStorage.setItem(
                "CAREERPILOT_BACKEND_URL",
                newUrl.trim().replace(/\/+$/, "")
            );
        }

        window.location.reload();
    };

})();

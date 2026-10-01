// CareerPilot Cloud API Adapter & Fetch Interceptor
// Automatically connects deployed frontend (Vercel) to the live backend
(function () {
  const isLocal =
    window.location.hostname === 'localhost' ||
    window.location.hostname === '127.0.0.1';

  // Live active backend URL
  const LIVE_CLOUD_URL = 'https://interdental-farcically-bernardina.ngrok-free.dev';

  const savedUrl = localStorage.getItem('CAREERPILOT_BACKEND_URL');
  const activeBackend = (savedUrl || (isLocal ? 'http://localhost:8089' : LIVE_CLOUD_URL)).replace(/\/+$/, '');

  window.CAREERPILOT_BACKEND = activeBackend;
  window.API_BASE = `${activeBackend}/api/students`;
  window.AUTH_BASE = `${activeBackend}/api/auth`;
  window.PREP_BASE = `${activeBackend}/api/prep/topics`;
  window.CONTEST_BASE = `${activeBackend}/api/contests`;

  console.log(`[CareerPilot] Active Backend URL: ${activeBackend} (isLocal: ${isLocal})`);

  // Monkey-patch window.fetch to automatically route localhost:8089 calls to the active live backend
  const originalFetch = window.fetch;
  window.fetch = function (resource, init = {}) {
    let url = typeof resource === 'string' ? resource : resource.url;

    if (url.includes('localhost:8089')) {
      url = url.replace('http://localhost:8089', activeBackend);
    } else if (url.startsWith('/api/')) {
      url = `${activeBackend}${url}`;
    }

    init = init || {};
    init.headers = init.headers || {};

    if (init.headers instanceof Headers) {
      if (!init.headers.has('ngrok-skip-browser-warning')) {
        init.headers.append('ngrok-skip-browser-warning', 'true');
      }
    } else if (Array.isArray(init.headers)) {
      init.headers.push(['ngrok-skip-browser-warning', 'true']);
    } else {
      init.headers['ngrok-skip-browser-warning'] = 'true';
    }

    if (typeof resource === 'string') {
      return originalFetch(url, init);
    } else {
      const newRequest = new Request(url, { ...resource, ...init });
      return originalFetch(newRequest, init);
    }
  };

  // Helper method to update backend URL dynamically from browser
  window.setCareerPilotBackend = function (newUrl) {
    if (!newUrl) {
      localStorage.removeItem('CAREERPILOT_BACKEND_URL');
    } else {
      localStorage.setItem('CAREERPILOT_BACKEND_URL', newUrl.trim());
    }
    window.location.reload();
  };
})();


const API_BASE = window.API_BASE || "http://localhost:8089/api/students";
const AUTH_BASE = window.AUTH_BASE || "http://localhost:8089/api/auth";
const CSRF_URL = "http://localhost:8089/api/csrf";
const TRANSITION_MS = 250;

const PAGE_QUERY = new URLSearchParams(window.location.search);

let oauthSetupMode = PAGE_QUERY.get('oauthSetup') === 'true';

let oauthContext = {
  userId: PAGE_QUERY.get('userId') || '',
  email: PAGE_QUERY.get('email') || '',
  name: PAGE_QUERY.get('name') || ''
};

// --------------------------------------------------
// API SECURITY HELPER
// --------------------------------------------------

async function secureFetch(url, options = {}) {

  // Get CSRF token first
  const csrfResponse = await fetch(CSRF_URL, {
    method: 'GET',
    credentials: 'include'
  });

  if (!csrfResponse.ok) {
    throw new Error('Could not obtain CSRF token');
  }

  const csrfData = await csrfResponse.json();

  const headers = {
    ...(options.headers || {}),
    [csrfData.headerName]: csrfData.token
  };

  // Send actual request with CSRF token and session cookie
  return fetch(url, {
    ...options,
    headers: headers,
    credentials: 'include'
  });
}

// --------------------------------------------------
// UTILITIES
// --------------------------------------------------

function buildUsernameSuggestion(name, email) {
  const source = (name && name.trim())
    ? name.trim()
    : ((email || '').split('@')[0] || 'student');

  const normalized = source
    .normalize('NFKD')
    .replace(/[^\x00-\x7F]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '.')
    .replace(/^\.+|\.+$/g, '')
    .replace(/\.{2,}/g, '.');

  if (normalized.length >= 3) return normalized;

  return `student${Math.floor(Math.random() * 9000) + 1000}`;
}

function clearOAuthQueryFromUrl() {
  const cleanPath = window.location.pathname;
  window.history.replaceState({}, document.title, cleanPath);
}

function showError(errEl, message) {
  errEl.querySelector('span').textContent = message;
  errEl.classList.add('visible');

  const input = errEl.closest('.field').querySelector('input');

  if (input) {
    input.classList.add('is-error');
  }
}

function clearError(errEl) {
  errEl.querySelector('span').textContent = '';
  errEl.classList.remove('visible');

  const input = errEl.closest('.field').querySelector('input');

  if (input) {
    input.classList.remove('is-error');
  }
}

function isValidEmail(val) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(val.trim());
}

async function parseApiResponse(response) {
  const ct = response.headers.get('content-type') || '';

  return ct.includes('application/json')
    ? response.json()
    : response.text();
}

// --------------------------------------------------
// GOOGLE LOGIN
// --------------------------------------------------

async function handleSocial(provider, flowMode = 'login') {

  if (provider === 'Google') {

    try {
      const response = await fetch(
        `${AUTH_BASE}/google/login-url?flow=${encodeURIComponent(flowMode)}`,
        {
          method: 'GET',
          credentials: 'include'
        }
      );

      const result = await parseApiResponse(response);

      if (!response.ok || typeof result !== 'object' || !result.authUrl) {
        throw new Error('Invalid OAuth login URL response');
      }

      window.location.href = result.authUrl;

    } catch (error) {
      console.error('Google login error:', error);
      alert('Google login is currently unavailable. Please try again.');
    }

  } else {
    alert(`${provider} OAuth is not yet implemented.`);
  }
}

// --------------------------------------------------
// PANEL SWITCH
// --------------------------------------------------

function switchPanel(target) {

  const loginPanel = document.getElementById('panel-login');
  const signupPanel = document.getElementById('panel-signup');

  const tabLogin = document.getElementById('tab-login');
  const tabSignup = document.getElementById('tab-signup');

  const slider = document.getElementById('tab-slider');

  const toSignup = target === 'signup';

  const outPanel = toSignup ? loginPanel : signupPanel;
  const inPanel = toSignup ? signupPanel : loginPanel;

  tabLogin.classList.toggle('active', !toSignup);
  tabSignup.classList.toggle('active', toSignup);

  slider.classList.toggle('to-right', toSignup);

  outPanel.classList.add('fade-out');

  setTimeout(() => {

    outPanel.classList.add('hidden');
    outPanel.classList.remove('fade-out');

    inPanel.classList.remove('hidden');
    inPanel.classList.add('fade-in');

    inPanel.addEventListener(
      'animationend',
      () => inPanel.classList.remove('fade-in'),
      { once: true }
    );

  }, TRANSITION_MS);

  resetForms();
}

function resetForms() {

  document.querySelectorAll('.field-error').forEach(clearError);

  document.querySelectorAll('input').forEach(el => {
    el.classList.remove('is-error');
  });

  document.querySelectorAll('.btn-primary').forEach(btn => {
    btn.disabled = true;
    btn.classList.remove('loading');
  });

  document.getElementById('strength-bar').style.display = 'none';
}

// --------------------------------------------------
// PASSWORD VISIBILITY
// --------------------------------------------------

document.querySelectorAll('.toggle-pw').forEach(btn => {

  btn.addEventListener('click', () => {

    const input = document.getElementById(
      btn.getAttribute('data-target')
    );

    const isPassword = input.type === 'password';

    input.type = isPassword ? 'text' : 'password';

    btn.querySelector('.icon-eye').style.display =
      isPassword ? 'none' : 'block';

    btn.querySelector('.icon-eye-off').style.display =
      isPassword ? 'block' : 'none';

  });

});

// --------------------------------------------------
// PASSWORD STRENGTH
// --------------------------------------------------

const STRENGTH_LEVELS = [
  { label: '', colors: [] },
  { label: 'Weak', colors: ['#F87171'] },
  { label: 'Fair', colors: ['#FB923C', '#FB923C'] },
  { label: 'Good', colors: ['#FBBF24', '#FBBF24', '#FBBF24'] },
  { label: 'Strong', colors: ['#34D399', '#34D399', '#34D399', '#34D399'] }
];

function calcStrength(pw) {

  let score = 0;

  if (pw.length >= 8) score++;
  if (pw.length >= 12) score++;
  if (/[A-Z]/.test(pw) && /[a-z]/.test(pw)) score++;
  if (/[0-9]/.test(pw)) score++;
  if (/[^A-Za-z0-9]/.test(pw)) score++;

  return Math.min(Math.ceil(score * 4 / 5), 4);
}

function updateStrength(pw) {

  const bar = document.getElementById('strength-bar');
  const lbl = document.getElementById('strength-label');

  const segs = [1, 2, 3, 4].map(i =>
    document.getElementById(`seg-${i}`)
  );

  if (!pw.length) {
    bar.style.display = 'none';
    return;
  }

  bar.style.display = 'block';

  const level = calcStrength(pw);
  const { label, colors } = STRENGTH_LEVELS[level];

  segs.forEach((seg, i) => {
    seg.style.background =
      colors[i] || 'rgba(255,255,255,0.07)';
  });

  lbl.textContent = label;
  lbl.style.color = colors[0] || 'transparent';
}

// --------------------------------------------------
// LOGIN ELEMENTS
// --------------------------------------------------

const loginEmail = document.getElementById('login-email');
const loginPassword = document.getElementById('login-password');

const btnLogin = document.getElementById('btn-login');

const loginEmailErr = document.getElementById('login-email-err');
const loginPwErr = document.getElementById('login-password-err');

const forgotModalOverlay =
  document.getElementById('forgot-modal-overlay');

const forgotModalClose =
  document.getElementById('forgot-modal-close');

const forgotCancelBtn =
  document.getElementById('forgot-cancel-btn');

const forgotForm =
  document.getElementById('form-forgot-password');

const forgotEmail =
  document.getElementById('forgot-email');

const forgotIdentifier =
  document.getElementById('forgot-identifier');

const forgotSupportNote =
  document.getElementById('forgot-support-note');

const forgotPasswordField =
  document.getElementById('forgot-password-field');

const forgotConfirmField =
  document.getElementById('forgot-confirm-field');

const forgotNewPassword =
  document.getElementById('forgot-new-password');

const forgotConfirmPassword =
  document.getElementById('forgot-confirm-password');

const forgotSubmitBtn =
  document.getElementById('forgot-submit-btn');

const forgotFormErr =
  document.getElementById('forgot-form-err');

let forgotIdentityVerified = false;

// --------------------------------------------------
// LOGIN VALIDATION
// --------------------------------------------------

function updateLoginBtn() {

  btnLogin.disabled = !(
    loginEmail.value.trim().length >= 3 &&
    loginPassword.value.length >= 8
  );
}

loginEmail.addEventListener('input', updateLoginBtn);
loginPassword.addEventListener('input', updateLoginBtn);

loginEmail.addEventListener('blur', () => {

  if (loginEmail.value && loginEmail.value.trim().length < 3) {
    showError(loginEmailErr, 'Enter username or email');
  } else {
    clearError(loginEmailErr);
  }

});

loginPassword.addEventListener('blur', () => {

  if (loginPassword.value && loginPassword.value.length < 8) {
    showError(loginPwErr, 'At least 8 characters required');
  } else {
    clearError(loginPwErr);
  }

});

// --------------------------------------------------
// LOGIN SUBMIT
// --------------------------------------------------

document.getElementById('form-login').addEventListener(
  'submit',
  async (e) => {

    e.preventDefault();

    const usernameOrEmailOk =
      loginEmail.value.trim().length >= 3;

    const pwOk =
      loginPassword.value.length >= 8;

    if (!usernameOrEmailOk) {
      showError(loginEmailErr, 'Enter username or email');
    }

    if (!pwOk) {
      showError(loginPwErr, 'At least 8 characters required');
    }

    if (!usernameOrEmailOk || !pwOk) return;

    btnLogin.classList.add('loading');
    btnLogin.disabled = true;

    clearError(loginPwErr);

    try {

      const response = await secureFetch(`${API_BASE}/login`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json'
        },
        body: JSON.stringify({
          email: loginEmail.value.trim(),
          password: loginPassword.value
        })
      });

      const result = await parseApiResponse(response);

      if (!response.ok) {

        showError(
          loginPwErr,
          (typeof result === 'string' && result.trim())
            ? result
            : 'Invalid username/email or password'
        );

        return;
      }

      const user =
        typeof result === 'object' && result !== null
          ? result
          : {};

      // Keep these for existing frontend compatibility.
      // They are NOT used as authentication credentials.
      localStorage.setItem('userEmail', user.email || '');

      if (user.username) {
        localStorage.setItem('userName', user.username);
      }

      if (user.id != null) {
        localStorage.setItem('studentId', String(user.id));
      } else {
        localStorage.removeItem('studentId');
      }

      window.location.href = 'dashboard.html';

    } catch (error) {

      console.error('Login error:', error);

      showError(
        loginPwErr,
        'Could not connect to server. Try again.'
      );

    } finally {

      btnLogin.classList.remove('loading');
      updateLoginBtn();

    }

  }
);

// --------------------------------------------------
// SIGNUP ELEMENTS
// --------------------------------------------------

const signupName = document.getElementById('signup-name');
const signupUsername = document.getElementById('signup-username');
const signupEmail = document.getElementById('signup-email');

const signupPw = document.getElementById('signup-password');
const signupConfirm = document.getElementById('signup-confirm');

const btnSignup = document.getElementById('btn-signup');

const signupNameErr =
  document.getElementById('signup-name-err');

const signupUsernameErr =
  document.getElementById('signup-username-err');

const signupEmailErr =
  document.getElementById('signup-email-err');

const signupPwErr =
  document.getElementById('signup-password-err');

const signupConfirmErr =
  document.getElementById('signup-confirm-err');

// --------------------------------------------------
// GOOGLE RETURN STATE
// --------------------------------------------------

function applyOAuthReturnState() {

  const oauthError = PAGE_QUERY.get('oauthError');

  const oauthSuccess =
    PAGE_QUERY.get('oauthSuccess') === 'true';

  if (oauthError) {

    switchPanel('login');

    showError(loginPwErr, oauthError);

    clearOAuthQueryFromUrl();

    return;
  }

  if (oauthSuccess && oauthContext.userId && oauthContext.email) {

    localStorage.setItem(
      'studentId',
      String(oauthContext.userId)
    );

    localStorage.setItem(
      'userEmail',
      oauthContext.email
    );

    if (oauthContext.name) {
      localStorage.setItem('userName', oauthContext.name);
    }

    clearOAuthQueryFromUrl();

    window.location.href = 'dashboard.html';

    return;
  }

  if (
    !oauthSetupMode ||
    !oauthContext.userId ||
    !oauthContext.email
  ) {
    return;
  }

  switchPanel('signup');

  signupName.value =
    oauthContext.name || oauthContext.email.split('@')[0];

  signupEmail.value = oauthContext.email;

  const googleDisplayName =
    (oauthContext.name || '').trim();

  signupUsername.value =
    googleDisplayName.length >= 3
      ? googleDisplayName
      : buildUsernameSuggestion(
          oauthContext.name,
          oauthContext.email
        );

  signupPw.value = '';
  signupConfirm.value = '';

  signupName.readOnly = true;
  signupEmail.readOnly = true;

  const signupTitle =
    document.querySelector('#panel-signup .form-title');

  const signupSub =
    document.querySelector('#panel-signup .form-sub');

  if (signupTitle) {
    signupTitle.textContent = 'Complete Google signup';
  }

  if (signupSub) {
    signupSub.textContent =
      'Confirm your username and create a password.';
  }

  const signupBtnText =
    btnSignup.querySelector('.btn-text');

  if (signupBtnText) {
    signupBtnText.textContent = 'Save and continue ->';
  }

  clearError(signupNameErr);
  clearError(signupEmailErr);
  clearError(signupUsernameErr);
  clearError(signupPwErr);
  clearError(signupConfirmErr);

  updateSignupBtn();

  signupUsername.focus();

  clearOAuthQueryFromUrl();
}

// --------------------------------------------------
// SIGNUP VALIDATION
// --------------------------------------------------

function updateSignupBtn() {

  const nameOk = oauthSetupMode
    ? signupName.value.trim().length >= 1
    : signupName.value.trim().split(/\s+/).length >= 2;

  const usernameOk =
    signupUsername.value.trim().length >= 3;

  const emailOk =
    isValidEmail(signupEmail.value);

  const pwOk =
    signupPw.value.length >= 8;

  const matchOk =
    signupConfirm.value === signupPw.value &&
    signupConfirm.value !== '';

  btnSignup.disabled = !(
    nameOk &&
    usernameOk &&
    emailOk &&
    pwOk &&
    matchOk
  );
}

signupPw.addEventListener('input', () => {
  updateStrength(signupPw.value);
  updateSignupBtn();
});

signupName.addEventListener('input', updateSignupBtn);
signupUsername.addEventListener('input', updateSignupBtn);
signupEmail.addEventListener('input', updateSignupBtn);
signupConfirm.addEventListener('input', updateSignupBtn);

signupName.addEventListener('blur', () => {

  if (oauthSetupMode) return;

  if (
    signupName.value &&
    signupName.value.trim().split(/\s+/).length < 2
  ) {
    showError(signupNameErr, 'Please enter your full name');
  } else if (signupName.value.trim()) {
    clearError(signupNameErr);
  }

});

signupUsername.addEventListener('blur', () => {

  if (
    signupUsername.value &&
    signupUsername.value.trim().length < 3
  ) {
    showError(
      signupUsernameErr,
      'Username must be at least 3 characters'
    );
  } else if (signupUsername.value.trim()) {
    clearError(signupUsernameErr);
  }

});

signupEmail.addEventListener('blur', () => {

  if (oauthSetupMode) return;

  if (
    signupEmail.value &&
    !isValidEmail(signupEmail.value)
  ) {
    showError(signupEmailErr, 'Enter a valid email address');
  } else {
    clearError(signupEmailErr);
  }

});

signupPw.addEventListener('blur', () => {

  if (signupPw.value && signupPw.value.length < 8) {
    showError(
      signupPwErr,
      'Password must be at least 8 characters'
    );
  } else {
    clearError(signupPwErr);
  }

});

signupConfirm.addEventListener('blur', () => {

  if (
    signupConfirm.value &&
    signupConfirm.value !== signupPw.value
  ) {
    showError(signupConfirmErr, 'Passwords do not match');
  } else if (signupConfirm.value) {
    clearError(signupConfirmErr);
  }

});

// --------------------------------------------------
// SIGNUP SUBMIT
// --------------------------------------------------

document.getElementById('form-signup').addEventListener(
  'submit',
  async (e) => {

    e.preventDefault();

    let valid = true;

    if (
      !oauthSetupMode &&
      (
        !signupName.value.trim() ||
        signupName.value.trim().split(/\s+/).length < 2
      )
    ) {
      showError(signupNameErr, 'Please enter your full name');
      valid = false;
    }

    if (
      !signupUsername.value.trim() ||
      signupUsername.value.trim().length < 3
    ) {
      showError(
        signupUsernameErr,
        'Username must be at least 3 characters'
      );

      valid = false;
    }

    if (
      !oauthSetupMode &&
      !isValidEmail(signupEmail.value)
    ) {
      showError(signupEmailErr, 'Enter a valid email address');
      valid = false;
    }

    if (signupPw.value.length < 8) {
      showError(
        signupPwErr,
        'Password must be at least 8 characters'
      );

      valid = false;
    }

    if (signupConfirm.value !== signupPw.value) {
      showError(signupConfirmErr, 'Passwords do not match');
      valid = false;
    }

    if (!valid) return;

    btnSignup.classList.add('loading');
    btnSignup.disabled = true;

    clearError(signupEmailErr);
    clearError(signupUsernameErr);

    try {

      // GOOGLE SIGNUP COMPLETION
      if (oauthSetupMode && oauthContext.userId) {

        const response = await secureFetch(
          `${AUTH_BASE}/google/complete-signup`,
          {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json'
            },
            body: JSON.stringify({
              userId: oauthContext.userId,
              username: signupUsername.value.trim(),
              password: signupPw.value
            })
          }
        );

        const result = await parseApiResponse(response);

        const msg =
          (typeof result === 'string' && result.trim())
            ? result
            : (
                response.ok
                  ? 'Google signup completed!'
                  : 'Could not complete Google signup.'
              );

        if (!response.ok) {

          if (msg.toLowerCase().includes('username')) {
            showError(signupUsernameErr, msg);
          } else if (msg.toLowerCase().includes('password')) {
            showError(signupPwErr, msg);
          } else {
            showError(signupConfirmErr, msg);
          }

          return;
        }

        localStorage.setItem(
          'studentId',
          String(oauthContext.userId)
        );

        localStorage.setItem(
          'userEmail',
          oauthContext.email
        );

        localStorage.setItem(
          'userName',
          signupUsername.value.trim()
        );

        window.location.href = 'dashboard.html';

        return;
      }

      // NORMAL SIGNUP
      const payload = {
        name: signupName.value.trim(),
        username: signupUsername.value.trim(),
        email: signupEmail.value.trim(),
        password: signupPw.value,
        authProvider: 'local',
        studentClass: '',
        skills: '',
        preferredDomain: ''
      };

      const response = await secureFetch(
        `${API_BASE}/signup`,
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json'
          },
          body: JSON.stringify(payload)
        }
      );

      const result = await parseApiResponse(response);

      const msg =
        (typeof result === 'string' && result.trim())
          ? result
          : (
              response.ok
                ? 'Account created!'
                : 'Signup failed. Please try again.'
            );

      if (!response.ok) {

        if (msg.toLowerCase().includes('email')) {
          showError(signupEmailErr, msg);
        } else if (msg.toLowerCase().includes('username')) {
          showError(signupUsernameErr, msg);
        } else {
          showError(signupPwErr, msg);
        }

        return;
      }

      alert(msg);

      loginEmail.value = payload.username;
      loginPassword.value = '';

      switchPanel('login');

      updateLoginBtn();

      loginPassword.focus();

    } catch (error) {

      console.error('Signup error:', error);

      showError(
        signupEmailErr,
        'Could not connect to server. Try again.'
      );

    } finally {

      btnSignup.classList.remove('loading');
      updateSignupBtn();

    }

  }
);

// --------------------------------------------------
// FORGOT PASSWORD
// --------------------------------------------------

function showForgotError(message) {

  forgotFormErr.querySelector('span').textContent = message;

  forgotFormErr.classList.add('visible');
}

function clearForgotError() {

  forgotFormErr.querySelector('span').textContent = '';

  forgotFormErr.classList.remove('visible');
}

function openForgotPasswordModal() {

  clearForgotError();

  forgotForm.reset();

  forgotIdentityVerified = false;

  forgotPasswordField.classList.add('hidden');
  forgotConfirmField.classList.add('hidden');

  forgotSupportNote.classList.remove('hidden');

  forgotSubmitBtn.querySelector('.btn-text').textContent =
    'Verify account';

  const prefillEmail = loginEmail.value.trim();

  if (isValidEmail(prefillEmail)) {
    forgotEmail.value = prefillEmail;
  }

  forgotModalOverlay.classList.remove('hidden');

  document.body.style.overflow = 'hidden';

  setTimeout(() => {

    if (forgotEmail.value) {
      forgotIdentifier.focus();
    } else {
      forgotEmail.focus();
    }

  }, 0);
}

function closeForgotPasswordModal() {

  forgotModalOverlay.classList.add('hidden');

  document.body.style.overflow = '';

  clearForgotError();

  forgotSubmitBtn.classList.remove('loading');

  forgotSubmitBtn.disabled = false;
}

function handleForgotPassword() {

  clearError(loginEmailErr);

  openForgotPasswordModal();
}

forgotModalClose.addEventListener(
  'click',
  closeForgotPasswordModal
);

forgotCancelBtn.addEventListener(
  'click',
  closeForgotPasswordModal
);

forgotModalOverlay.addEventListener('click', (event) => {

  if (event.target === forgotModalOverlay) {
    closeForgotPasswordModal();
  }

});

document.addEventListener('keydown', (event) => {

  if (
    event.key === 'Escape' &&
    !forgotModalOverlay.classList.contains('hidden')
  ) {
    closeForgotPasswordModal();
  }

});

// --------------------------------------------------
// FORGOT PASSWORD SUBMIT
// --------------------------------------------------

forgotForm.addEventListener('submit', async (event) => {

  event.preventDefault();

  const email = forgotEmail.value.trim();
  const identifier = forgotIdentifier.value.trim();

  const newPassword = forgotNewPassword.value;
  const confirmPassword = forgotConfirmPassword.value;

  clearForgotError();

  if (!isValidEmail(email)) {

    showForgotError('Enter your registered email address.');

    forgotEmail.focus();

    return;
  }

  if (!identifier) {

    showForgotError('Enter your username or full name.');

    forgotIdentifier.focus();

    return;
  }

  if (forgotIdentityVerified) {

    if (newPassword.length < 8) {

      showForgotError(
        'New password must be at least 8 characters.'
      );

      forgotNewPassword.focus();

      return;
    }

    if (confirmPassword !== newPassword) {

      showForgotError('Passwords do not match.');

      forgotConfirmPassword.focus();

      return;
    }
  }

  forgotSubmitBtn.classList.add('loading');
  forgotSubmitBtn.disabled = true;

  try {

    const endpoint = forgotIdentityVerified
      ? `${API_BASE}/forgot-password`
      : `${API_BASE}/forgot-password/verify`;

    const payload = forgotIdentityVerified
      ? {
          email,
          identifier,
          newPassword
        }
      : {
          email,
          identifier
        };

    const response = await secureFetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json'
      },
      body: JSON.stringify(payload)
    });

    const result = await parseApiResponse(response);

    const message =
      (typeof result === 'string' && result.trim())
        ? result
        : (
            response.ok
              ? (
                  forgotIdentityVerified
                    ? 'Password reset successful!'
                    : 'Identity verified!'
                )
              : 'Request failed.'
          );

    if (!response.ok) {

      if (response.status === 404) {

        showForgotError(
          'No account found for this email.'
        );

      } else if (response.status === 401) {

        showForgotError(
          'Verification failed. Username or full name does not match this email.'
        );

      } else {

        showForgotError(message);

      }

      return;
    }

    if (!forgotIdentityVerified) {

      forgotIdentityVerified = true;

      forgotPasswordField.classList.remove('hidden');
      forgotConfirmField.classList.remove('hidden');

      forgotSupportNote.classList.add('hidden');

      forgotSubmitBtn.querySelector('.btn-text').textContent =
        'Reset password';

      forgotNewPassword.focus();

      return;
    }

    closeForgotPasswordModal();

    loginEmail.value = email;
    loginPassword.value = '';

    updateLoginBtn();

    alert(message);

    loginPassword.focus();

  } catch (error) {

    console.error('Forgot password error:', error);

    showForgotError('Could not connect to server.');

  } finally {

    forgotSubmitBtn.classList.remove('loading');

    forgotSubmitBtn.disabled = false;

  }

});

// --------------------------------------------------
// INITIALIZE PAGE
// --------------------------------------------------

applyOAuthReturnState();

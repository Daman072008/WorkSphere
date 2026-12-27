/* ==========================================================================
   WorkSphere — Real Backend Authentication Logic (Spring Boot + JWT)
   Zero plain-text passwords are ever stored in browser localStorage.
   ========================================================================== */

(function () {
  const api = window.WorkSphereAPI;
  const REMEMBER_KEY = 'worksphere_remember_v2';

  // Ensure config.js loaded cleanly (prevents stale browser cache TypeError)
  if (!api || typeof api.request !== 'function') {
    const alertBox = document.getElementById('loginAlert');
    const alertText = document.getElementById('loginAlertText');
    if (alertBox && alertText) {
      alertText.textContent = 'Page files are out of date. Please press Ctrl + F5 to hard-refresh.';
      alertBox.classList.add('show');
    }
    return;
  }

  // Clean up legacy local-only password storage keys if present
  localStorage.removeItem('worksphere_users_v1');
  localStorage.removeItem('worksphere_data_v1');
  localStorage.removeItem('worksphere_data_v2');
  localStorage.removeItem('worksphere_session');
  localStorage.removeItem('worksphere_remember');

  // DOM References
  const tabLogin = document.getElementById('tabLogin');
  const tabSignup = document.getElementById('tabSignup');
  const authHeading = document.getElementById('authHeading');
  const authSubheading = document.getElementById('authSubheading');

  const loginForm = document.getElementById('loginForm');
  const emailInput = document.getElementById('email');
  const passwordInput = document.getElementById('password');
  const togglePasswordBtn = document.getElementById('togglePassword');
  const rememberMeCheckbox = document.getElementById('rememberMe');
  const loginSubmitBtn = document.getElementById('loginSubmitBtn');
  const loginBtnText = document.getElementById('loginBtnText');

  const signupForm = document.getElementById('signupForm');
  const signupNameInput = document.getElementById('signupName');
  const signupEmailInput = document.getElementById('signupEmail');
  const signupRoleSelect = document.getElementById('signupRole');
  const signupTitleInput = document.getElementById('signupTitle');
  const signupPasswordInput = document.getElementById('signupPassword');
  const toggleSignupPasswordBtn = document.getElementById('toggleSignupPassword');
  const signupSubmitBtn = document.getElementById('signupSubmitBtn');
  const signupBtnText = document.getElementById('signupBtnText');

  const switchToSignupLink = document.getElementById('switchToSignupLink');
  const switchToLoginLink = document.getElementById('switchToLoginLink');

  const loginAlert = document.getElementById('loginAlert');
  const loginAlertText = document.getElementById('loginAlertText');

  // Forgot Password Modal References
  const forgotLink = document.getElementById('forgotPasswordLink');
  const forgotModal = document.getElementById('forgotModal');
  const closeForgotModal = document.getElementById('closeForgotModal');
  const cancelForgotBtn = document.getElementById('cancelForgotBtn');
  const forgotForm = document.getElementById('forgotForm');
  const resetEmailInput = document.getElementById('resetEmail');

  // ---------- UI Helpers ----------
  function showToast(message, type) {
    const container = document.getElementById('toastContainer');
    const toast = document.createElement('div');
    toast.className = 'toast' + (type === 'error' ? ' toast-error' : type === 'info' ? ' toast-info' : '');
    const icon = type === 'error' ? 'fa-circle-xmark' : type === 'info' ? 'fa-circle-info' : 'fa-circle-check';
    const iconEl = document.createElement('i');
    iconEl.className = `fa-solid ${icon}`;
    const span = document.createElement('span');
    span.textContent = message;
    toast.append(iconEl, span);
    container.appendChild(toast);

    setTimeout(() => {
      toast.style.opacity = '0';
      toast.style.transition = 'opacity 0.25s ease';
      setTimeout(() => toast.remove(), 250);
    }, 3400);
  }

  function showError(message) {
    loginAlertText.textContent = message;
    loginAlert.classList.add('show');
  }

  function hideError() {
    loginAlert.classList.remove('show');
  }

  function setMode(mode) {
    hideError();
    const isSignup = mode === 'signup';

    tabLogin.classList.toggle('active', !isSignup);
    tabLogin.setAttribute('aria-selected', String(!isSignup));
    tabSignup.classList.toggle('active', isSignup);
    tabSignup.setAttribute('aria-selected', String(isSignup));

    loginForm.classList.toggle('is-hidden', isSignup);
    signupForm.classList.toggle('is-hidden', !isSignup);

    if (isSignup) {
      authHeading.textContent = 'Create your account';
      authSubheading.textContent = 'Register securely with WorkSphere (first user can bootstrap Admin).';
    } else {
      authHeading.textContent = 'Sign in to WorkSphere';
      authSubheading.textContent = 'Enter your registered email and password to continue.';
    }
  }

  // ---------- Tab & Link Listeners ----------
  tabLogin.addEventListener('click', () => setMode('login'));
  tabSignup.addEventListener('click', () => setMode('signup'));
  switchToSignupLink.addEventListener('click', (e) => {
    e.preventDefault();
    setMode('signup');
  });
  switchToLoginLink.addEventListener('click', (e) => {
    e.preventDefault();
    setMode('login');
  });

  // ---------- Password Visibility Toggles ----------
  function wirePasswordToggle(button, input) {
    button.addEventListener('click', () => {
      const isPassword = input.type === 'password';
      input.type = isPassword ? 'text' : 'password';
      const icon = button.querySelector('i');
      icon.className = isPassword ? 'fa-regular fa-eye-slash' : 'fa-regular fa-eye';
      button.setAttribute('aria-label', isPassword ? 'Hide password' : 'Show password');
    });
  }

  wirePasswordToggle(togglePasswordBtn, passwordInput);
  wirePasswordToggle(toggleSignupPasswordBtn, signupPasswordInput);

  [emailInput, passwordInput, signupNameInput, signupEmailInput, signupPasswordInput].forEach((el) => {
    el.addEventListener('input', hideError);
  });

  // ---------- Initial Mode, Remembered Email & Live Server Status ----------
  const params = new URLSearchParams(window.location.search);
  setMode(params.get('mode') === 'signup' ? 'signup' : 'login');

  const rememberedEmail = localStorage.getItem(REMEMBER_KEY);
  if (rememberedEmail) {
    emailInput.value = rememberedEmail;
    rememberMeCheckbox.checked = true;
  }

  (async function checkServerStatus() {
    const bar = document.getElementById('loginServerStatus');
    if (!bar) return;
    const text = bar.querySelector('span');
    try {
      const res = await api.request('/health', { skipAuth: true, timeoutMs: 8000 });
      if (res && res.status === 'UP') {
        bar.className = 'server-status-bar online';
        text.textContent = 'Backend connected · Ready';
      }
    } catch {
      bar.className = 'server-status-bar offline';
      text.textContent = 'Backend offline — start Spring Boot on port 8080';
    }
  })();

  // ---------- Handle Sign In (POST /api/auth/login) ----------
  loginForm.addEventListener('submit', async (event) => {
    event.preventDefault();
    hideError();

    const email = emailInput.value.trim().toLowerCase();
    const password = passwordInput.value;
    const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

    if (!email || !emailPattern.test(email)) {
      showError('Please enter a valid email address.');
      emailInput.focus();
      return;
    }
    if (!password) {
      showError('Please enter your password.');
      passwordInput.focus();
      return;
    }

    loginSubmitBtn.classList.add('loading');
    loginSubmitBtn.disabled = true;
    loginBtnText.textContent = 'Signing in...';

    try {
      const res = await api.request('/auth/login', {
        method: 'POST',
        skipAuth: true,
        body: JSON.stringify({ email, password })
      });

      if (rememberMeCheckbox.checked) {
        localStorage.setItem(REMEMBER_KEY, email);
      } else {
        localStorage.removeItem(REMEMBER_KEY);
      }

      api.setToken(res.token);
      localStorage.setItem(api.SESSION_KEY, JSON.stringify(api.normalizeUser(res.user)));
      window.location.href = 'dashboard.html?v=9';
    } catch (err) {
      showError(err.message || 'Invalid email or password.');
      loginSubmitBtn.classList.remove('loading');
      loginSubmitBtn.disabled = false;
      loginBtnText.textContent = 'Sign In';
    }
  });

  // ---------- Handle Create Account (POST /api/auth/register) ----------
  signupForm.addEventListener('submit', async (event) => {
    event.preventDefault();
    hideError();

    const name = signupNameInput.value.trim();
    const email = signupEmailInput.value.trim().toLowerCase();
    const role = signupRoleSelect.value;
    const jobTitle = signupTitleInput.value.trim() || role;
    const password = signupPasswordInput.value;
    const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

    if (name.length < 2) {
      showError('Please enter your full name (at least 2 characters).');
      signupNameInput.focus();
      return;
    }
    if (!email || !emailPattern.test(email)) {
      showError('Please enter a valid work email address.');
      signupEmailInput.focus();
      return;
    }
    if (password.length < 6) {
      showError('Password must be at least 6 characters long.');
      signupPasswordInput.focus();
      return;
    }

    signupSubmitBtn.classList.add('loading');
    signupSubmitBtn.disabled = true;
    signupBtnText.textContent = 'Creating account...';

    try {
      const res = await api.request('/auth/register', {
        method: 'POST',
        skipAuth: true,
        body: JSON.stringify({
          name,
          email,
          password,
          role: api.roleToApi(role),
          jobTitle
        })
      });

      api.setToken(res.token);
      localStorage.setItem(api.SESSION_KEY, JSON.stringify(api.normalizeUser(res.user)));
      localStorage.setItem(REMEMBER_KEY, email);
      window.location.href = 'dashboard.html?v=9';
    } catch (err) {
      showError(err.message || 'Could not create account.');
      signupSubmitBtn.classList.remove('loading');
      signupSubmitBtn.disabled = false;
      signupBtnText.textContent = 'Create Account & Open Workspace';
    }
  });

  // ---------- Forgot Password Info Modal ----------
  function openForgot() {
    resetEmailInput.value = emailInput.value.trim();
    forgotModal.classList.add('open');
  }

  function closeForgot() {
    forgotModal.classList.remove('open');
  }

  forgotLink.addEventListener('click', (e) => {
    e.preventDefault();
    openForgot();
  });

  closeForgotModal.addEventListener('click', closeForgot);
  cancelForgotBtn.addEventListener('click', closeForgot);
  forgotModal.addEventListener('click', (e) => {
    if (e.target === forgotModal) closeForgot();
  });

  forgotForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const targetEmail = resetEmailInput.value.trim().toLowerCase();
    if (!targetEmail) return;
    closeForgot();
    showToast(`Ask your Workspace Admin to reset the password for ${targetEmail}.`, 'info');
  });
})();

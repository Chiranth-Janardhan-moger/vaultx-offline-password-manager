/**
 * VaultX Landing Page Interactive Script
 * Zero dependencies, accessible, GPU-friendly motion & offline Web Crypto
 */

document.addEventListener('DOMContentLoaded', () => {
  const prefersReducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  // 1. Scroll progress bar & header scroll state
  const header = document.querySelector('.site-header');
  const progressBar = document.getElementById('scrollProgressBar');
  const syncScroll = () => {
    const scrollTop = window.scrollY;
    if (header) header.classList.toggle('scrolled', scrollTop > 20);
    if (progressBar) {
      const maxScroll = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
      const ratio = Math.min(1, Math.max(0, scrollTop / maxScroll));
      progressBar.style.transform = `scaleX(${ratio})`;
    }
  };
  window.addEventListener('scroll', syncScroll, { passive: true });
  window.addEventListener('resize', syncScroll, { passive: true });
  syncScroll();

  // 2. Scroll-spy for floating nav pill
  const navLinks = Array.from(document.querySelectorAll('.nav-item-link[data-section]'));
  const observedSections = navLinks
    .map(link => document.getElementById(link.dataset.section))
    .filter(Boolean);

  if ('IntersectionObserver' in window && observedSections.length) {
    const navObserver = new IntersectionObserver((entries) => {
      entries.forEach(entry => {
        if (entry.isIntersecting) {
          const id = entry.target.id;
          navLinks.forEach(link => link.classList.toggle('active', link.dataset.section === id));
        }
      });
    }, { rootMargin: '-38% 0px -52% 0px' });
    observedSections.forEach(sec => navObserver.observe(sec));
  }

  // 3. Staggered Scroll Reveals
  const revealEls = document.querySelectorAll('.reveal');
  if (!prefersReducedMotion && 'IntersectionObserver' in window) {
    const revealObs = new IntersectionObserver((entries, obs) => {
      entries.forEach(entry => {
        if (entry.isIntersecting) {
          entry.target.classList.add('is-visible');
          obs.unobserve(entry.target);
        }
      });
    }, { threshold: 0.12, rootMargin: '0px 0px -30px 0px' });
    revealEls.forEach(el => revealObs.observe(el));
  } else {
    revealEls.forEach(el => el.classList.add('is-visible'));
  }

  // 4. Pointer Spotlight & Hero Phone Subtle 3D Tilt
  if (!prefersReducedMotion && window.matchMedia('(pointer: fine)').matches) {
    document.querySelectorAll('.spotlight-card').forEach(card => {
      card.addEventListener('pointermove', (e) => {
        const rect = card.getBoundingClientRect();
        card.style.setProperty('--mx', `${e.clientX - rect.left}px`);
        card.style.setProperty('--my', `${e.clientY - rect.top}px`);
      });
    });

    const heroVisual = document.getElementById('heroVisual');
    const heroPhone = document.getElementById('heroPhoneTilt');
    if (heroVisual && heroPhone) {
      heroVisual.addEventListener('pointermove', (e) => {
        const rect = heroVisual.getBoundingClientRect();
        const x = (e.clientX - rect.left) / rect.width - 0.5;
        const y = (e.clientY - rect.top) / rect.height - 0.5;
        heroPhone.style.transform = `rotateY(${x * 8}deg) rotateX(${-y * 6}deg)`;
      });
      heroVisual.addEventListener('pointerleave', () => {
        heroPhone.style.transform = '';
      });
    }
  }

  // 5. Hero Live 30s TOTP Countdown Simulation
  const totpRing = document.getElementById('heroTotpRing');
  const totpSec = document.getElementById('heroTotpSec');
  const totpCode = document.getElementById('heroTotpCode');
  const demoTotpCodes = ['482 915', '727 568', '047 169', '913 402'];
  if (totpRing && totpSec && totpCode) {
    const circumference = 2 * Math.PI * 15; // 94.247
    let lastPeriod = -1;
    const tickTotp = () => {
      const nowSec = Math.floor(Date.now() / 1000);
      const period = Math.floor(nowSec / 30);
      const remaining = 30 - (nowSec % 30);
      totpSec.textContent = String(remaining);
      const offset = circumference * (1 - remaining / 30);
      totpRing.style.strokeDashoffset = offset.toFixed(2);
      totpRing.style.stroke = remaining <= 5 ? 'var(--accent-amber)' : 'var(--brand-primary)';
      if (period !== lastPeriod) {
        lastPeriod = period;
        totpCode.textContent = demoTotpCodes[period % demoTotpCodes.length];
      }
    };
    tickTotp();
    setInterval(tickTotp, 1000);
  }

  // 6. Mobile Menu Drawer Toggle
  const menuBtn = document.querySelector('.mobile-menu-btn');
  const drawer = document.querySelector('.mobile-nav-drawer');
  const closeBtn = document.querySelector('.mobile-drawer-close');

  function setDrawerOpen(open) {
    if (!drawer || !menuBtn) return;
    drawer.classList.toggle('open', open);
    drawer.setAttribute('aria-hidden', String(!open));
    menuBtn.setAttribute('aria-expanded', String(open));
  }

  if (menuBtn && drawer) {
    menuBtn.addEventListener('click', () => setDrawerOpen(!drawer.classList.contains('open')));
    if (closeBtn) closeBtn.addEventListener('click', () => setDrawerOpen(false));
    drawer.addEventListener('click', (e) => {
      if (e.target === drawer) setDrawerOpen(false);
    });
    drawer.querySelectorAll('a').forEach(link => {
      link.addEventListener('click', () => setDrawerOpen(false));
    });
  }

  // 7. Toast Notification Helper
  const toast = document.getElementById('toastNotice');
  const toastText = document.getElementById('toastNoticeText');
  let toastTimer = null;

  function showToast(message) {
    if (!toast || !toastText) return;
    toastText.textContent = message;
    toast.classList.add('show');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      toast.classList.remove('show');
    }, 2400);
  }

  // 8. Interactive v2.0.0 Screenshots Gallery
  const screenshotData = [
    {
      img: 'assets/screenshots/1.png',
      alt: 'VaultX Login screen with Biometric Unlock and recovery key link',
      badge: 'AUTHENTICATION',
      title: 'Biometric & Master Unlock',
      desc: 'Unlock with your master password or hardware-backed biometrics bound to Android Keystore, with optional 24-character local recovery key support.',
      highlights: [
        'Hardware-backed Keystore cipher via BiometricPrompt.CryptoObject',
        'Persistent failed-attempt lockout throttling',
        'Optional 24-character random recovery key'
      ]
    },
    {
      img: 'assets/screenshots/2.png',
      alt: 'VaultX Workspaces switcher sheet with Personal and Work spaces',
      badge: 'WORKSPACES',
      title: 'Isolated Personal & Work Spaces',
      desc: 'Keep personal logins, work credentials, and side projects cleanly separated with instant long-press quick-flip switching in the top bar.',
      highlights: [
        'Dedicated Personal, Work, and custom workspaces',
        'Long-press header pill to flip spaces in one tap',
        'Workspace-scoped tags, cards, and password counts'
      ]
    },
    {
      img: 'assets/screenshots/3.png',
      alt: 'VaultX Dashboard showing expanded account entry and live 2FA code',
      badge: 'VAULT & INLINE 2FA',
      title: 'Vault Dashboard & Quick Reveal',
      desc: 'Expand any saved account to inspect masked passwords, copy usernames, or grab its live 6-digit TOTP code with scoped 1-second updates.',
      highlights: [
        'Inline 2FA code & countdown right inside expanded entries',
        'Service logos, custom tags, and favorite accent styling',
        'Instant IME-aware search filtering'
      ]
    },
    {
      img: 'assets/screenshots/4.png',
      alt: 'VaultX 2FA Authenticator sheet displaying rotating 6-digit code and timer ring',
      badge: '2FA AUTHENTICATOR',
      title: 'Built-In TOTP Authenticator',
      desc: 'Dedicated offline authenticator sheet with live 30-second progress rings, one-tap copy, offline QR scanning, and batch imports.',
      highlights: [
        'RFC 6238 SHA1 6-digit codes with Base32 secret validation',
        'Offline CameraX + ZXing QR code scanner',
        'Batch import from Google Auth, Aegis, 2FAS & Ente Auth'
      ]
    },
    {
      img: 'assets/screenshots/5.png',
      alt: 'VaultX Stacked Card Wallet displaying encrypted Visa card',
      badge: 'CARD WALLET',
      title: 'Stacked Payment & Identity Wallet',
      desc: 'Store credit cards, national IDs, and passes in a crisp overlapping deck with custom gradients and selective masked sharing.',
      highlights: [
        'Custom card gradients for payment cards, IDs & passes',
        'Single-tap detail view with masked field reveal toggles',
        'Multi-select bulk Move and Delete actions'
      ]
    },
    {
      img: 'assets/screenshots/6.png',
      alt: 'VaultX Password Generator screen set to 64 characters',
      badge: 'ENTROPY GENERATION',
      title: 'CSPRNG Password Generator',
      desc: 'Generate high-entropy passwords from 8 to 64 characters backed by java.security.SecureRandom with custom length and character toggles.',
      highlights: [
        'Vertical length slider from 8 to 64 characters',
        'Toggleable Uppercase, Lowercase, Numbers & Symbols',
        'Real-time strength gauge and floating Copy action'
      ]
    },
    {
      img: 'assets/screenshots/7.png',
      alt: 'VaultX Offline Password Health screen showing 100 percent security score',
      badge: 'PASSWORD HEALTH',
      title: 'Offline Password Health Audit',
      desc: 'Audit your active workspace completely offline to detect weak or reused passwords with an animated score ring and one-tap Fix links.',
      highlights: [
        '100% offline strength & reuse analysis per workspace',
        'Filterable Strong, Weak, and Reused password tabs',
        'Jump straight into editing weak accounts'
      ]
    },
    {
      img: 'assets/screenshots/8.png',
      alt: 'VaultX Settings screen showing General, Security, Backup & Restore, and App Info',
      badge: 'MODULAR SETTINGS',
      title: 'Clear Privacy & Backup Controls',
      desc: 'Configure System/Light/Dark themes, FLAG_SECURE screenshot blocking, clipboard auto-clear, and single-file SAF Auto-Backups in one structured hub.',
      highlights: [
        'Searchable Settings index with quick Password Health FAB',
        'Scheduled single-file .vxb Auto-Backup + Undo Last Restore',
        'Zero internet, network state, or storage permissions'
      ]
    }
  ];

  const galleryImg = document.getElementById('galleryImg');
  const galleryCopyBox = document.getElementById('galleryCopyBox');
  const galleryBadge = document.getElementById('galleryBadge');
  const galleryTitle = document.getElementById('galleryTitle');
  const galleryDesc = document.getElementById('galleryDesc');
  const galleryHighlights = document.getElementById('galleryHighlights');
  const galleryTabs = Array.from(document.querySelectorAll('.gallery-tab-btn'));
  const thumbDots = Array.from(document.querySelectorAll('#galleryThumbs .thumb-dot'));
  const galleryPrevBtn = document.getElementById('galleryPrevBtn');
  const galleryNextBtn = document.getElementById('galleryNextBtn');
  const galleryCounter = document.getElementById('galleryCounter');
  let activeGalleryIndex = 0;

  function updateGallery(index) {
    const safeIdx = ((index % screenshotData.length) + screenshotData.length) % screenshotData.length;
    const data = screenshotData[safeIdx];
    activeGalleryIndex = safeIdx;

    if (galleryImg) {
      galleryImg.classList.add('is-swapping');
      if (galleryCopyBox) galleryCopyBox.classList.add('is-swapping');
      setTimeout(() => {
        galleryImg.src = data.img;
        galleryImg.alt = data.alt;
        galleryImg.classList.remove('is-swapping');
        if (galleryCopyBox) galleryCopyBox.classList.remove('is-swapping');
      }, 130);
    }

    if (galleryBadge) galleryBadge.textContent = data.badge;
    if (galleryTitle) galleryTitle.textContent = data.title;
    if (galleryDesc) galleryDesc.textContent = data.desc;
    if (galleryCounter) galleryCounter.textContent = `${safeIdx + 1} / ${screenshotData.length}`;

    if (galleryHighlights) {
      galleryHighlights.replaceChildren(
        ...data.highlights.map(item => {
          const li = document.createElement('li');
          li.className = 'gallery-highlight-item';
          li.innerHTML = '<svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="20 6 9 17 4 12"></polyline></svg>';
          const span = document.createElement('span');
          span.textContent = item;
          li.appendChild(span);
          return li;
        })
      );
    }

    galleryTabs.forEach((tab, i) => {
      tab.classList.toggle('active', i === safeIdx);
      tab.setAttribute('aria-selected', String(i === safeIdx));
    });
    thumbDots.forEach((dot, i) => {
      dot.classList.toggle('active', i === safeIdx);
    });
  }

  galleryTabs.forEach((tab, idx) => {
    tab.addEventListener('click', () => updateGallery(idx));
    tab.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowRight') {
        e.preventDefault();
        const next = (idx + 1) % galleryTabs.length;
        updateGallery(next);
        galleryTabs[next].focus();
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        const prev = (idx - 1 + galleryTabs.length) % galleryTabs.length;
        updateGallery(prev);
        galleryTabs[prev].focus();
      }
    });
  });

  thumbDots.forEach((dot, idx) => dot.addEventListener('click', () => updateGallery(idx)));
  if (galleryPrevBtn) galleryPrevBtn.addEventListener('click', () => updateGallery(activeGalleryIndex - 1));
  if (galleryNextBtn) galleryNextBtn.addEventListener('click', () => updateGallery(activeGalleryIndex + 1));

  // 9. Interactive Cryptographic Format Inspector
  const CRYPTO_FORMATS = {
    live: {
      sep: ':',
      tokens: [
        { label: 'gcm', tone: 'blue', title: 'Authenticated Cipher', desc: 'AES-256-GCM AEAD mode guarantees both confidentiality and tamper detection for every vault write.' },
        { label: 'v2', tone: 'sky', title: 'Format Version', desc: 'Current native VaultX v2.0.0 live vault schema; older AES-CBC vaults migrate automatically on unlock.' },
        { label: 'ivHex (12B)', tone: 'amber', title: 'Random 96-bit Nonce', desc: 'Unique 12-byte random IV generated per write via SecureRandom, stored hex-encoded before the ciphertext.' },
        { label: 'ciphertext + 128b tag', tone: 'emerald', title: 'AES-GCM Payload + Tag', desc: 'Base64-encoded vault JSON plus 128-bit GCM authentication tag written atomically via temp file + fd.sync().' }
      ]
    },
    backup: {
      sep: '·',
      tokens: [
        { label: 'vxb v2.2', tone: 'blue', title: 'Portable Container', desc: 'Self-contained encrypted export container written via Android Storage Access Framework; excludes master password wrap keys.' },
        { label: 'PBKDF2 600k', tone: 'sky', title: 'Single-Pass Stretching', desc: 'Derives 512 bits in one PBKDF2-HMAC-SHA256 pass with a random 16-byte salt from your export passphrase.' },
        { label: 'AES-256-CBC (EncKey)', tone: 'amber', title: 'Domain-Separated Encryption', desc: 'First derived sub-key encrypts passwords, cards, authenticator secrets, workspaces, and tags cleanly.' },
        { label: 'HMAC-SHA256 (AuthKey)', tone: 'emerald', title: 'Encrypt-then-MAC Integrity', desc: 'Second derived sub-key signs the container and rejects any modified or corrupted backup before decryption.' }
      ]
    }
  };

  const tokenStrip = document.getElementById('cryptoTokenStrip');
  const tokenExplain = document.getElementById('cryptoTokenExplain');
  const modeBtns = Array.from(document.querySelectorAll('.crypto-mode-btn'));
  let activeCryptoMode = 'live';
  let activeTokenIdx = 0;

  function renderCryptoFormat(mode, tokenIdx = 0) {
    const spec = CRYPTO_FORMATS[mode];
    if (!spec || !tokenStrip || !tokenExplain) return;
    activeCryptoMode = mode;
    activeTokenIdx = Math.min(tokenIdx, spec.tokens.length - 1);

    tokenStrip.replaceChildren();
    spec.tokens.forEach((tok, idx) => {
      if (idx > 0) {
        const sep = document.createElement('span');
        sep.className = 'crypto-sep';
        sep.textContent = spec.sep;
        tokenStrip.appendChild(sep);
      }
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = `crypto-token crypto-token-${tok.tone}${idx === activeTokenIdx ? ' active' : ''}`;
      btn.textContent = tok.label;
      btn.addEventListener('click', () => renderCryptoFormat(mode, idx));
      tokenStrip.appendChild(btn);
    });

    const selected = spec.tokens[activeTokenIdx];
    tokenExplain.replaceChildren();
    const strong = document.createElement('strong');
    strong.textContent = `${selected.title}: `;
    tokenExplain.appendChild(strong);
    tokenExplain.appendChild(document.createTextNode(selected.desc));

    modeBtns.forEach(btn => {
      const match = btn.dataset.mode === mode;
      btn.classList.toggle('active', match);
      btn.setAttribute('aria-selected', String(match));
    });
  }

  modeBtns.forEach(btn => btn.addEventListener('click', () => renderCryptoFormat(btn.dataset.mode, 0)));
  renderCryptoFormat('live', 0);

  // 10. Interactive Browser CSPRNG Password Generator Tool
  const genOutput = document.getElementById('genPasswordOutput');
  const genLengthSlider = document.getElementById('genLengthSlider');
  const genLengthVal = document.getElementById('genLengthVal');
  const genUpper = document.getElementById('genOptUpper');
  const genLower = document.getElementById('genOptLower');
  const genNumbers = document.getElementById('genOptNumbers');
  const genSymbols = document.getElementById('genOptSymbols');
  const genRefreshBtn = document.getElementById('genRefreshBtn');
  const genCopyBtn = document.getElementById('genCopyBtn');
  const strengthBar = document.getElementById('strengthBarFill');
  const strengthLabel = document.getElementById('strengthLabel');

  const CHAR_SETS = {
    upper: 'ABCDEFGHIJKLMNOPQRSTUVWXYZ',
    lower: 'abcdefghijklmnopqrstuvwxyz',
    numbers: '0123456789',
    symbols: '!@#$%^&*()_+-=[]{}|;:,.<>?'
  };

  function uniformRandomIndex(max) {
    const limit = Math.floor(0x100000000 / max) * max;
    const buf = new Uint32Array(1);
    while (true) {
      window.crypto.getRandomValues(buf);
      if (buf[0] < limit) return buf[0] % max;
    }
  }

  function generatePassword(animateText = false) {
    let charset = '';
    if (genUpper && genUpper.checked) charset += CHAR_SETS.upper;
    if (genLower && genLower.checked) charset += CHAR_SETS.lower;
    if (genNumbers && genNumbers.checked) charset += CHAR_SETS.numbers;
    if (genSymbols && genSymbols.checked) charset += CHAR_SETS.symbols;

    if (!charset) {
      if (genLower) genLower.checked = true;
      charset = CHAR_SETS.lower;
    }

    const length = genLengthSlider ? parseInt(genLengthSlider.value, 10) : 20;
    if (genLengthVal) genLengthVal.textContent = String(length);

    let password = '';
    for (let i = 0; i < length; i++) {
      password += charset[uniformRandomIndex(charset.length)];
    }

    if (genOutput) {
      if (animateText && !prefersReducedMotion) {
        genOutput.style.opacity = '0.45';
        setTimeout(() => {
          genOutput.textContent = password;
          genOutput.style.opacity = '1';
        }, 90);
      } else {
        genOutput.textContent = password;
      }
    }
    updateStrength(password, charset.length);
  }

  function updateStrength(password, poolSize) {
    if (!strengthBar || !strengthLabel) return;
    const entropy = password.length * Math.log2(poolSize || 26);

    let pct = 25;
    let label = 'Weak';
    let color = 'var(--accent-rose)';

    if (entropy >= 80) {
      pct = 100;
      label = 'Unbreakable';
      color = 'var(--accent-emerald)';
    } else if (entropy >= 60) {
      pct = 75;
      label = 'Strong';
      color = 'var(--brand-primary)';
    } else if (entropy >= 40) {
      pct = 50;
      label = 'Fair';
      color = 'var(--accent-amber)';
    }

    strengthBar.style.width = `${pct}%`;
    strengthBar.style.backgroundColor = color;
    strengthLabel.textContent = `${label} (${Math.round(entropy)} bits)`;
    strengthLabel.style.color = color;
  }

  if (genLengthSlider) genLengthSlider.addEventListener('input', () => generatePassword(false));
  [genUpper, genLower, genNumbers, genSymbols].forEach(cb => {
    if (cb) cb.addEventListener('change', () => generatePassword(true));
  });

  if (genRefreshBtn) {
    genRefreshBtn.addEventListener('click', () => {
      genRefreshBtn.style.transform = 'rotate(180deg)';
      setTimeout(() => { genRefreshBtn.style.transform = 'rotate(0deg)'; }, 240);
      generatePassword(true);
    });
  }

  if (genCopyBtn) {
    genCopyBtn.addEventListener('click', () => {
      if (genOutput && genOutput.textContent) {
        navigator.clipboard.writeText(genOutput.textContent).then(() => {
          showToast('Generated password copied');
        }).catch(() => {
          showToast('Unable to access clipboard');
        });
      }
    });
  }

  generatePassword(false);

  // 11. Smooth FAQ Accordion
  const faqItems = document.querySelectorAll('.faq-item');
  faqItems.forEach(item => {
    const trigger = item.querySelector('.faq-trigger');
    if (trigger) {
      trigger.addEventListener('click', () => {
        const isOpen = item.classList.contains('open');
        faqItems.forEach(other => {
          if (other !== item) {
            other.classList.remove('open');
            const otherBtn = other.querySelector('.faq-trigger');
            if (otherBtn) otherBtn.setAttribute('aria-expanded', 'false');
          }
        });
        item.classList.toggle('open');
        trigger.setAttribute('aria-expanded', String(!isOpen));
      });
    }
  });
});

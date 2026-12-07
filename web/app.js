import {
  LAYOUT_PRESETS,
  getPresetById,
  loadPdfDocument,
  renderPdfPageCanvas,
  cleanCanvasLossless,
  renderSheetCanvas,
  buildPrintablePdf,
  compressImageFileToRawBase64,
} from "./pdf-engine.js";

import {
  SUPPORT_EMAIL,
  DEFAULT_PRICING_CONFIG,
  computeBrowserDeviceHash,
  completePendingRedirectSignIn,
  signInWithGoogleWeb,
  signOutWeb,
  subscribeAuth,
  checkIsAdminUser,
  ensureUserAccountDoc,
  observeUserAccount,
  observeDeviceQuota,
  observePricingConfig,
  observeMyPaymentRequests,
  observeAllPaymentRequestsAdmin,
  computeEffectiveFreeConversionsLeft,
  hasActivePremium,
  getRemainingPremiumDays,
  consumeConversionCredit,
  submitPaymentScreenshot,
  approvePaymentRequestAdmin,
  rejectPaymentRequestAdmin,
  savePricingConfigAdmin,
} from "./firebase-client.js";

const DEFAULT_QR_SRC = "./app/src/main/res/drawable/img_upi_qr_default.png";

// --- App State ---
const state = {
  authReady: false,
  user: null,
  isAdmin: false,
  deviceHash: "",
  userAccount: null,
  deviceQuota: null,
  pricingConfig: { ...DEFAULT_PRICING_CONFIG },
  myPayments: [],
  allPaymentsAdmin: [],
  authError: "",

  // UI Navigation
  tab: "home", // home | convert | settings | admin
  step: 1, // 1..4
  adminFilter: "pending", // pending | approved | rejected | config
  theme: localStorage.getItem("sp_theme") || "light",

  // Multi-PDF Studio State
  docs: [], // { id, name, pageCount, pdfDoc }
  docsMap: new Map(),
  slides: [], // { uid, docId, docName, pageNumber, thumbUrl, selected }
  isLoadingPdfs: false,
  loadProgressText: "",

  // Print Config
  config: {
    presetId: "SLIDES_4",
    orientation: "LANDSCAPE",
    colorMode: "BW", // BW | COLOR
    cleanBackground: true,
    showBorders: true,
    previewMode: "AFTER", // AFTER | BEFORE
  },

  // Export State
  isExporting: false,
  exportProgress: 0,
  exportStatusText: "",
  lastExportSummary: null, // { fileName, totalSheets, totalSlides, avgInkSaved, downloadUrl }

  // Paywall State
  paywallOpen: false,
  selectedProofBase64: "",
  isSubmittingPayment: false,

  // Legal / Info Modal
  infoModal: null, // { title, html }
  zoomImageSrc: "",
};

let unsubs = [];
let previewRenderToken = 0;

function clearSubscriptions() {
  for (const u of unsubs) {
    try { u(); } catch (_) {}
  }
  unsubs = [];
}

function escapeHtml(str) {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function toImgSrc(rawBase64, fallback = "") {
  if (!rawBase64) return fallback;
  return rawBase64.startsWith("data:") ? rawBase64 : `data:image/jpeg;base64,${rawBase64}`;
}

function showToast(msg) {
  const el = document.getElementById("toast");
  if (!el) return;
  el.textContent = msg;
  el.classList.remove("hidden");
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => el.classList.add("hidden"), 3200);
}

function applyTheme() {
  document.documentElement.setAttribute("data-theme", state.theme);
  localStorage.setItem("sp_theme", state.theme);
}

function getEffectiveQuota() {
  const premium = hasActivePremium(state.userAccount);
  const accountFree = state.userAccount ? Number(state.userAccount.freeConversionsLeft ?? 2) : 2;
  const deviceUsed = state.deviceQuota ? Number(state.deviceQuota.freeConversionsUsed ?? 0) : 0;
  const effectiveLeft = computeEffectiveFreeConversionsLeft(accountFree, deviceUsed);
  const deviceExhausted = !premium && deviceUsed >= 2 && accountFree > 0;
  return {
    isPremium: premium,
    remainingDays: getRemainingPremiumDays(state.userAccount),
    effectiveLeft,
    hasAccess: premium || effectiveLeft > 0,
    deviceExhausted,
  };
}

function getLatestPendingPayment() {
  return state.myPayments.find((p) => p.status === "pending") || null;
}

function getSelectedSlides() {
  return state.slides.filter((s) => s.selected);
}

// --- Initialization ---
async function boot() {
  applyTheme();
  if (window.pdfjsLib) {
    window.pdfjsLib.GlobalWorkerOptions.workerSrc =
      "https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.worker.min.js";
  }

  state.deviceHash = await computeBrowserDeviceHash();
  const redirectErr = await completePendingRedirectSignIn();
  if (redirectErr) {
    state.authError = formatAuthError(redirectErr);
  }

  subscribeAuth(async (user) => {
    clearSubscriptions();
    state.user = user;
    state.authReady = true;
    state.userAccount = null;
    state.deviceQuota = null;
    state.myPayments = [];
    state.allPaymentsAdmin = [];
    state.isAdmin = false;

    if (!user) {
      render();
      return;
    }

    state.authError = "";
    try {
      await ensureUserAccountDoc(user);
    } catch (err) {
      console.error("Account init error:", err);
    }

    state.isAdmin = await checkIsAdminUser(user);

    unsubs.push(
      observeUserAccount(user.uid, (acc) => {
        state.userAccount = acc;
        render();
      }),
      observeDeviceQuota(state.deviceHash, (dq) => {
        state.deviceQuota = dq;
        render();
      }),
      observePricingConfig((cfg) => {
        state.pricingConfig = cfg;
        render();
      }),
      observeMyPaymentRequests(user.uid, (list) => {
        state.myPayments = list;
        render();
      })
    );

    if (state.isAdmin) {
      unsubs.push(
        observeAllPaymentRequestsAdmin((list) => {
          state.allPaymentsAdmin = list;
          render();
        })
      );
    }

    render();
  });

  render();
}

function formatAuthError(err) {
  const code = err?.code || "";
  if (code === "auth/unauthorized-domain") {
    return `Domain "${window.location.hostname}" needs to be authorized once in Firebase Console → Authentication → Settings → Authorized domains.`;
  }
  if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") {
    return "Sign-in was cancelled. Tap the button again to continue.";
  }
  return err?.message || "Could not sign in with Google. Please try again.";
}

// --- Multi-PDF Handling ---
async function handlePdfFilesAdded(fileList) {
  const files = Array.from(fileList || []).filter(
    (f) => f.type === "application/pdf" || f.name.toLowerCase().endsWith(".pdf")
  );
  if (files.length === 0) {
    showToast("Please select one or more PDF files.");
    return;
  }

  state.tab = "convert";
  state.step = 1;
  state.isLoadingPdfs = true;
  state.loadProgressText = `Loading ${files.length} PDF file(s)...`;
  render();

  const quota = getEffectiveQuota();
  const maxPages = quota.isPremium
    ? state.pricingConfig.premiumPageLimit
    : state.pricingConfig.freePageLimit;

  try {
    for (const file of files) {
      const docId = `doc_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
      const { pdfDoc, numPages, thumbs } = await loadPdfDocument(file, (p, total) => {
        state.loadProgressText = `Reading ${file.name} (${p}/${total})...`;
        const progEl = document.getElementById("pdfLoadText");
        if (progEl) progEl.textContent = state.loadProgressText;
      });

      if (state.slides.length + numPages > maxPages) {
        showToast(
          quota.isPremium
            ? `Page limit is ${maxPages} slides per export.`
            : `Free limit is ${maxPages} slides. Upgrade to Premium for up to ${state.pricingConfig.premiumPageLimit} slides!`
        );
      }

      state.docs.push({ id: docId, name: file.name, pageCount: numPages });
      state.docsMap.set(docId, pdfDoc);

      for (const t of thumbs) {
        if (state.slides.length >= maxPages) break;
        state.slides.push({
          uid: `${docId}_${t.pageNumber}`,
          docId,
          docName: file.name,
          pageNumber: t.pageNumber,
          thumbUrl: t.thumbUrl,
          selected: true,
        });
      }
    }
    showToast(`Added ${files.length} PDF file(s) (${state.slides.length} slides ready).`);
  } catch (err) {
    console.error(err);
    showToast(err?.message || "Failed to read PDF file.");
  } finally {
    state.isLoadingPdfs = false;
    state.loadProgressText = "";
    render();
  }
}

function removePdfDoc(docId) {
  state.docs = state.docs.filter((d) => d.id !== docId);
  state.docsMap.delete(docId);
  state.slides = state.slides.filter((s) => s.docId !== docId);
  render();
}

function resetStudioToHome() {
  if (state.lastExportSummary?.downloadUrl) {
    try { URL.revokeObjectURL(state.lastExportSummary.downloadUrl); } catch (_) {}
  }
  state.docs = [];
  state.docsMap.clear();
  state.slides = [];
  state.step = 1;
  state.lastExportSummary = null;
  state.tab = "home";
  render();
}

// --- Live Step 4 Output Preview ---
async function updateLivePreviewCanvas() {
  const host = document.getElementById("previewCanvasWrap");
  if (!host) return;

  const selected = getSelectedSlides();
  if (selected.length === 0) return;

  const token = ++previewRenderToken;
  const preset = getPresetById(state.config.presetId);
  const firstChunk = selected.slice(0, preset.perSheet);
  const totalSheets = Math.ceil(selected.length / preset.perSheet);

  host.innerHTML = `<div class="text-muted" style="padding:48px 12px;">Rendering crisp preview...</div>`;

  try {
    const rendered = [];
    const slidePx = preset.perSheet <= 2 ? 900 : preset.perSheet <= 4 ? 720 : 540;
    for (const s of firstChunk) {
      if (token !== previewRenderToken) return;
      const pdfDoc = state.docsMap.get(s.docId);
      if (!pdfDoc) continue;
      const raw = await renderPdfPageCanvas(pdfDoc, s.pageNumber, slidePx);
      if (state.config.previewMode === "BEFORE") {
        rendered.push(raw);
      } else {
        const { canvas: cleaned } = cleanCanvasLossless(raw, {
          colorMode: state.config.colorMode,
          cleanBackground: state.config.cleanBackground,
        });
        rendered.push(cleaned);
      }
    }
    if (token !== previewRenderToken) return;
    const sheetCanvas = renderSheetCanvas(rendered, state.config, 0, totalSheets, 1100);
    host.innerHTML = "";
    host.appendChild(sheetCanvas);
  } catch (err) {
    console.error("Preview error:", err);
    host.innerHTML = `<div class="text-muted" style="padding:36px;">Could not render preview.</div>`;
  }
}

// --- Export Printable PDF ---
async function handleExportPdf() {
  const selected = getSelectedSlides();
  if (selected.length === 0) {
    showToast("Select at least 1 slide to build your PDF.");
    return;
  }

  const quota = getEffectiveQuota();
  if (!quota.hasAccess) {
    state.paywallOpen = true;
    render();
    return;
  }

  state.isExporting = true;
  state.exportProgress = 5;
  state.exportStatusText = "Verifying conversion access...";
  render();

  try {
    // 1. Atomically reserve/consume credit in Firestore (strictly enforced by firestore.rules)
    await consumeConversionCredit(state.user.uid, state.deviceHash);

    // 2. Render & clean all slides on-device
    state.exportStatusText = "Cleaning slides & fitting layout...";
    render();

    const result = await buildPrintablePdf({
      selectedSlides: selected,
      docsMap: state.docsMap,
      config: state.config,
      onProgress: (done, total, sheet, sheets) => {
        state.exportProgress = Math.min(98, Math.round((done / Math.max(1, total)) * 90) + 8);
        state.exportStatusText = `Processing slide ${done} of ${total} (Sheet ${sheet}/${sheets})...`;
        const fill = document.getElementById("exportProgressFill");
        const txt = document.getElementById("exportProgressText");
        if (fill) fill.style.width = `${state.exportProgress}%`;
        if (txt) txt.textContent = state.exportStatusText;
      },
    });

    const baseName = (state.docs[0]?.name || "Lecture_Notes")
      .replace(/\.pdf$/i, "")
      .replace(/[^a-zA-Z0-9_-]+/g, "_")
      .slice(0, 32);
    const fileName = `Smart_Printable_${baseName}.pdf`;
    const downloadUrl = URL.createObjectURL(result.blob);

    // Trigger direct browser download
    const a = document.createElement("a");
    a.href = downloadUrl;
    a.download = fileName;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);

    state.lastExportSummary = {
      fileName,
      totalSheets: result.totalSheets,
      totalSlides: result.totalSlides,
      avgInkSaved: result.avgInkSaved,
      downloadUrl,
    };
  } catch (err) {
    console.error("Export failed:", err);
    if (err?.code === "QUOTA_EXCEEDED" || err?.message === "QUOTA_EXCEEDED") {
      state.paywallOpen = true;
      showToast("Free trial conversions finished. Upgrade to Premium to continue!");
    } else {
      showToast(err?.message || "Could not build PDF. Please try again.");
    }
  } finally {
    state.isExporting = false;
    state.exportProgress = 0;
    render();
  }
}

// --- Rendering ---
function render() {
  const root = document.getElementById("app");
  if (!root) return;

  if (!state.authReady) {
    root.innerHTML = `
      <div class="auth-screen">
        <div class="auth-hero">
          <img class="auth-logo" src="./app/src/main/res/drawable/ic_smart_printable_app_logo.png" alt="Smart Printable" />
          <h1>Smart Printable</h1>
          <p>Loading your study workspace...</p>
        </div>
      </div>`;
    return;
  }

  if (!state.user) {
    root.innerHTML = renderAuthScreen();
    bindAuthEvents();
    return;
  }

  const quota = getEffectiveQuota();
  const topPill = quota.isPremium
    ? `<span class="pill pill-pro">★ Premium · ${quota.remainingDays}d</span>`
    : `<span class="pill ${quota.effectiveLeft > 0 ? "pill-free" : "pill-danger"}">${quota.effectiveLeft} Free Left</span>`;

  let bodyHtml = "";
  if (state.tab === "home") bodyHtml = renderHomeTab(quota);
  else if (state.tab === "convert") bodyHtml = renderConvertTab(quota);
  else if (state.tab === "settings") bodyHtml = renderSettingsTab(quota);
  else if (state.tab === "admin" && state.isAdmin) bodyHtml = renderAdminTab();
  else bodyHtml = renderHomeTab(quota);

  root.innerHTML = `
    <div class="app-shell">
      <header class="topbar">
        <div class="brand">
          <img class="brand-logo" src="./app/src/main/res/drawable/ic_smart_printable_app_logo.png" alt="Logo" />
          <div>
            <div class="brand-title">Smart Printable</div>
            <div class="brand-sub">Lecture PDF to Crisp Notes</div>
          </div>
        </div>
        ${topPill}
      </header>

      <main class="main-content">
        ${bodyHtml}
      </main>

      <nav class="bottom-nav">
        <div class="bottom-nav-inner">
          <button class="nav-btn ${state.tab === "home" ? "active" : ""}" data-nav="home">
            <span>🏠</span><span>Home</span>
          </button>
          <button class="nav-btn ${state.tab === "convert" ? "active" : ""}" data-nav="convert">
            <span>📄</span><span>Convert</span>
          </button>
          <button class="nav-btn ${state.tab === "settings" ? "active" : ""}" data-nav="settings">
            <span>⚙️</span><span>Settings</span>
          </button>
          ${
            state.isAdmin
              ? `<button class="nav-btn ${state.tab === "admin" ? "active" : ""}" data-nav="admin">
                  <span>🛡️</span><span>Admin</span>
                </button>`
              : ""
          }
        </div>
      </nav>
    </div>

    ${state.paywallOpen ? renderPaywallModal(quota) : ""}
    ${state.lastExportSummary ? renderExportCompleteModal() : ""}
    ${state.isExporting ? renderExportProgressModal() : ""}
    ${state.infoModal ? renderInfoModal() : ""}
    ${state.zoomImageSrc ? renderZoomModal() : ""}
  `;

  bindAppEvents();

  if (state.tab === "convert" && state.step === 4 && getSelectedSlides().length > 0) {
    updateLivePreviewCanvas();
  }
}

function renderAuthScreen() {
  return `
    <div class="auth-screen">
      <div class="auth-hero">
        <img class="auth-logo" src="./app/src/main/res/drawable/ic_smart_printable_app_logo.png" alt="Smart Printable Logo" />
        <h1>Smart Printable</h1>
        <p>Convert dark coaching board PDFs &amp; lecture slides into clean, white, Xerox-ready study sheets directly in your browser.</p>
      </div>

      ${
        state.authError
          ? `<div class="banner banner-danger">
               <div class="banner-title">Sign-In Notice</div>
               <div>${escapeHtml(state.authError)}</div>
             </div>`
          : ""
      }

      <div class="card gap-10">
        <button id="googleSignInBtn" class="google-btn">
          <svg width="20" height="20" viewBox="0 0 48 48" aria-hidden="true">
            <path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"/>
            <path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"/>
            <path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z"/>
            <path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"/>
          </svg>
          <span>Continue with Google</span>
        </button>
        <p class="text-muted text-center">Start with 2 free printable PDF conversions · 100% private on-device cleaning</p>
      </div>

      <div class="card gap-10">
        <div class="setting-title">Why Students Choose Smart Printable</div>
        <div class="text-muted">✓ Removes black coaching backgrounds without erasing formulas or diagrams</div>
        <div class="text-muted">✓ Merge multiple lecture PDFs &amp; fit 1 to 12 slides per sheet</div>
        <div class="text-muted">✓ Saves up to 80% printing &amp; Xerox cost before Board Exams</div>
      </div>
    </div>`;
}

function renderPendingBanner() {
  const pending = getLatestPendingPayment();
  if (!pending) return "";
  return `
    <div class="banner banner-warn">
      <div class="banner-title">⏳ Payment Screenshot Under Admin Review</div>
      <div>We received your ₹${escapeHtml(pending.amountInr)} payment proof. Our Admin will verify it and activate your Premium access shortly (usually within 24 hours).</div>
    </div>`;
}

function renderHomeTab(quota) {
  const firstName = escapeHtml((state.user?.displayName || "Student").split(" ")[0]);
  const totalConverted = Number(state.userAccount?.totalConversions || 0);
  const cfg = state.pricingConfig;

  return `
    ${renderPendingBanner()}

    ${
      quota.deviceExhausted
        ? `<div class="banner banner-danger">
             <div class="banner-title">Free Trial Limit Reached on This Device</div>
             <div>This device has already used its 2 free conversions. Upgrade to Premium for unlimited conversions with your account!</div>
           </div>`
        : ""
    }

    <section class="hero-card">
      <h2>Hello, ${firstName}! 👋</h2>
      <p>Turn dark coaching slides &amp; multiple chapter PDFs into clean, white, Xerox-ready notes in seconds.</p>
      <label class="btn btn-white btn-full" for="homePdfPicker">
        <span>➕ Select PDF Files (Single or Multiple)</span>
      </label>
      <input id="homePdfPicker" type="file" accept="application/pdf,.pdf" multiple class="hidden" />
    </section>

    <div class="card row-between">
      <div>
        <div class="setting-title">${quota.isPremium ? "Premium Plan Active ★" : "Your Free Trial Quota"}</div>
        <div class="setting-sub">
          ${
            quota.isPremium
              ? `Unlimited PDF conversions · ${quota.remainingDays} day(s) remaining`
              : `${quota.effectiveLeft} of 2 free conversions remaining · ${totalConverted} PDFs built`
          }
        </div>
      </div>
      ${
        !quota.isPremium
          ? `<button class="btn btn-primary btn-sm" id="openPaywallBtn">Upgrade ₹${cfg.priceInr}</button>`
          : `<span class="pill pill-pro">Active</span>`
      }
    </div>

    ${
      !quota.isPremium
        ? `<div class="card gap-10">
             <div class="row-between">
               <div class="setting-title">Unlock Unlimited Exam Printing</div>
               <span class="pill pill-pro">₹${cfg.priceInr} <s style="opacity:.65">₹${cfg.originalPriceInr}</s></span>
             </div>
             <div class="text-muted">Unlimited conversions for ${cfg.durationDays} days · Up to ${cfg.premiumPageLimit} slides per export · Simple UPI screenshot verification (no UTR typing!).</div>
             <button class="btn btn-accent btn-full" id="homeUpgradeBtn">Get Premium for ₹${cfg.priceInr} / ${cfg.durationDays} Days</button>
           </div>`
        : ""
    }
  `;
}

function renderConvertTab(quota) {
  const stepLabels = ["1. PDFs", "2. Slides", "3. Layout", "4. Preview"];
  const stepperHtml = `
    <div class="stepper">
      ${stepLabels
        .map((lbl, idx) => {
          const s = idx + 1;
          const cls = s === state.step ? "active" : s < state.step ? "done" : "";
          return `<div class="step-chip ${cls}">${lbl}</div>`;
        })
        .join("")}
    </div>`;

  let stepContent = "";
  if (state.step === 1) stepContent = renderStep1Pdfs();
  else if (state.step === 2) stepContent = renderStep2Slides();
  else if (state.step === 3) stepContent = renderStep3Layout();
  else stepContent = renderStep4Preview(quota);

  return `${stepperHtml}${stepContent}`;
}

function renderStep1Pdfs() {
  return `
    <div class="card gap-10">
      <div class="row-between">
        <div>
          <div class="setting-title">Step 1: Add Lecture PDFs</div>
          <div class="setting-sub">You can upload 1 or merge multiple PDFs together</div>
        </div>
      </div>

      <label class="btn btn-soft btn-full" for="step1PdfPicker">
        <span>${state.docs.length === 0 ? "📂 Choose PDF Files" : "➕ Add More PDF Files"}</span>
      </label>
      <input id="step1PdfPicker" type="file" accept="application/pdf,.pdf" multiple class="hidden" />

      ${
        state.isLoadingPdfs
          ? `<div class="banner banner-warn">
               <div class="banner-title" id="pdfLoadText">${escapeHtml(state.loadProgressText)}</div>
               <div>Processing directly on your device...</div>
             </div>`
          : ""
      }

      ${
        state.docs.length > 0
          ? `<div class="file-list">
               ${state.docs
                 .map(
                   (d) => `
                   <div class="file-row">
                     <div class="file-meta">
                       <div class="file-name">📄 ${escapeHtml(d.name)}</div>
                       <div class="file-sub">${d.pageCount} slide(s)</div>
                     </div>
                     <button class="btn btn-outline btn-sm" data-remove-doc="${escapeHtml(d.id)}">Remove</button>
                   </div>`
                 )
                 .join("")}
             </div>
             <div class="row-between" style="margin-top:6px;">
               <div class="setting-sub">Total: <strong>${state.slides.length}</strong> slides loaded</div>
               <button class="btn btn-primary" id="toStep2Btn">Next: Select Slides →</button>
             </div>`
          : `<div class="text-muted text-center" style="padding:18px 8px;">No PDFs selected yet. Pick your coaching slides or notes to begin.</div>`
      }
    </div>`;
}

function renderStep2Slides() {
  const selectedCount = getSelectedSlides().length;
  return `
    <div class="card gap-10">
      <div class="row-between">
        <div>
          <div class="setting-title">Step 2: Select Slides</div>
          <div class="setting-sub">${selectedCount} of ${state.slides.length} slides selected</div>
        </div>
        <div class="gap-8">
          <button class="btn btn-outline btn-sm" id="selectAllSlidesBtn">All</button>
          <button class="btn btn-outline btn-sm" id="deselectAllSlidesBtn">None</button>
        </div>
      </div>

      <div class="slide-grid">
        ${state.slides
          .map(
            (s, i) => `
            <button class="slide-tile ${s.selected ? "selected" : "excluded"}" data-toggle-slide="${escapeHtml(s.uid)}" title="Slide ${i + 1}">
              <img src="${s.thumbUrl}" alt="Slide ${i + 1}" loading="lazy" />
              <span class="slide-badge">#${i + 1}</span>
              <span class="slide-check">${s.selected ? "✓" : "×"}</span>
            </button>`
          )
          .join("")}
      </div>

      <div class="row-between" style="margin-top:8px;">
        <button class="btn btn-outline" id="backToStep1Btn">← Back</button>
        <button class="btn btn-primary" id="toStep3Btn" ${selectedCount === 0 ? "disabled" : ""}>Next: Choose Layout →</button>
      </div>
    </div>`;
}

function renderStep3Layout() {
  const selectedCount = getSelectedSlides().length;
  const preset = getPresetById(state.config.presetId);
  const sheets = Math.ceil(selectedCount / preset.perSheet);

  return `
    <div class="card gap-10">
      <div>
        <div class="setting-title">Step 3: Choose Sheet Layout</div>
        <div class="setting-sub">${selectedCount} slides → <strong>${sheets} printable A4 sheet(s)</strong></div>
      </div>

      <div class="layout-grid">
        ${LAYOUT_PRESETS.map(
          (p) => `
          <button class="layout-card ${state.config.presetId === p.id ? "selected" : ""}" data-select-preset="${p.id}">
            <div class="layout-title">${p.label} / Page</div>
            <div class="layout-desc">${p.desc}</div>
          </button>`
        ).join("")}
      </div>

      <div style="margin-top:4px;">
        <div class="field-label">Page Orientation</div>
        <div class="seg-row">
          <button class="seg-btn ${state.config.orientation === "PORTRAIT" ? "active" : ""}" data-orientation="PORTRAIT">Portrait (Vertical)</button>
          <button class="seg-btn ${state.config.orientation === "LANDSCAPE" ? "active" : ""}" data-orientation="LANDSCAPE">Landscape (Horizontal)</button>
        </div>
      </div>

      <div class="row-between" style="margin-top:8px;">
        <button class="btn btn-outline" id="backToStep2Btn">← Back</button>
        <button class="btn btn-primary" id="toStep4Btn">Next: Output Preview →</button>
      </div>
    </div>`;
}

function renderStep4Preview(quota) {
  const selectedCount = getSelectedSlides().length;
  const preset = getPresetById(state.config.presetId);
  const totalSheets = Math.ceil(selectedCount / preset.perSheet);

  return `
    <div class="card gap-10">
      <div class="row-between">
        <div>
          <div class="setting-title">Output Preview</div>
          <div class="setting-sub">${selectedCount} slides · ${totalSheets} A4 sheet(s)</div>
        </div>
        <button class="btn btn-outline btn-sm" id="backToStep3Btn">← Layout</button>
      </div>

      <div class="preview-stage">
        <div class="seg-row">
          <button class="seg-btn ${state.config.previewMode === "AFTER" ? "active" : ""}" data-preview-mode="AFTER">After (Cleaned)</button>
          <button class="seg-btn ${state.config.previewMode === "BEFORE" ? "active" : ""}" data-preview-mode="BEFORE">Before (Original)</button>
        </div>
        <div id="previewCanvasWrap" class="preview-canvas-wrap">
          <div class="text-muted" style="padding:40px;">Preparing live preview...</div>
        </div>
      </div>

      <div>
        <div class="field-label">Print Colour Mode</div>
        <div class="seg-row">
          <button class="seg-btn ${state.config.colorMode === "COLOR" ? "active" : ""}" data-color-mode="COLOR">🎨 Colour Print</button>
          <button class="seg-btn ${state.config.colorMode === "BW" ? "active" : ""}" data-color-mode="BW">🖨️ B&amp;W Xerox</button>
        </div>
      </div>

      <div class="toggle-row">
        <span>Clean Background (White Paper)</span>
        <input type="checkbox" class="switch" id="toggleCleanBg" ${state.config.cleanBackground ? "checked" : ""} />
      </div>

      <div class="toggle-row">
        <span>Slide Border</span>
        <input type="checkbox" class="switch" id="toggleBorders" ${state.config.showBorders ? "checked" : ""} />
      </div>

      <button class="btn btn-primary btn-full" id="buildPdfBtn">
        <span>${quota.hasAccess ? "✨ Build & Save Printable PDF" : "🔒 Upgrade to Build PDF"}</span>
      </button>
    </div>`;
}

function renderSettingsTab(quota) {
  const email = escapeHtml(state.user?.email || "");
  const name = escapeHtml(state.user?.displayName || "Student");
  const support = escapeHtml(state.pricingConfig.supportEmail || SUPPORT_EMAIL);

  return `
    <div class="card gap-10">
      <div class="row-between">
        <div>
          <div class="setting-title">${name}</div>
          <div class="setting-sub">${email}</div>
        </div>
        <span class="pill ${quota.isPremium ? "pill-pro" : "pill-free"}">
          ${quota.isPremium ? `★ Premium (${quota.remainingDays}d)` : `${quota.effectiveLeft} Free Left`}
        </span>
      </div>
      ${
        !quota.isPremium
          ? `<button class="btn btn-accent btn-full" id="settingsUpgradeBtn">Upgrade to Premium · ₹${state.pricingConfig.priceInr}</button>`
          : ""
      }
    </div>

    <div class="card">
      <div class="setting-item">
        <div>
          <div class="setting-title">App Appearance</div>
          <div class="setting-sub">Switch between Light and Dark theme</div>
        </div>
        <button class="btn btn-outline btn-sm" id="toggleThemeBtn">
          ${state.theme === "dark" ? "☀️ Light" : "🌙 Dark"}
        </button>
      </div>

      <button class="setting-item" id="shareAppBtn">
        <div>
          <div class="setting-title">Share Smart Printable</div>
          <div class="setting-sub">Share website link with classmates</div>
        </div>
        <span>↗</span>
      </button>

      <button class="setting-item" id="helpSupportBtn">
        <div>
          <div class="setting-title">Help &amp; Support</div>
          <div class="setting-sub">${support}</div>
        </div>
        <span>›</span>
      </button>

      <button class="setting-item" id="privacyBtn">
        <div>
          <div class="setting-title">Privacy Policy</div>
          <div class="setting-sub">How we keep your notes 100% private</div>
        </div>
        <span>›</span>
      </button>

      <button class="setting-item" id="termsBtn">
        <div>
          <div class="setting-title">Terms of Service</div>
          <div class="setting-sub">Fair usage &amp; Premium license terms</div>
        </div>
        <span>›</span>
      </button>

      <button class="setting-item" id="refundBtn">
        <div>
          <div class="setting-title">Refund Policy</div>
          <div class="setting-sub">Manual UPI verification &amp; support</div>
        </div>
        <span>›</span>
      </button>

      <button class="setting-item" id="signOutBtn">
        <div>
          <div class="setting-title" style="color:var(--danger);">Sign Out</div>
          <div class="setting-sub">Switch Google account</div>
        </div>
        <span>→</span>
      </button>
    </div>

    <div class="text-muted text-center" style="padding:8px 0;">
      100% Private On-Device PDF Engine · v1.0
    </div>`;
}

function renderAdminTab() {
  const counts = {
    pending: state.allPaymentsAdmin.filter((p) => p.status === "pending").length,
    approved: state.allPaymentsAdmin.filter((p) => p.status === "approved").length,
    rejected: state.allPaymentsAdmin.filter((p) => p.status === "rejected").length,
  };

  const tabsHtml = `
    <div class="stepper">
      <button class="step-chip ${state.adminFilter === "pending" ? "active" : ""}" data-admin-tab="pending">Pending (${counts.pending})</button>
      <button class="step-chip ${state.adminFilter === "approved" ? "active" : ""}" data-admin-tab="approved">Approved (${counts.approved})</button>
      <button class="step-chip ${state.adminFilter === "rejected" ? "active" : ""}" data-admin-tab="rejected">Rejected (${counts.rejected})</button>
      <button class="step-chip ${state.adminFilter === "config" ? "active" : ""}" data-admin-tab="config">Pricing/QR</button>
    </div>`;

  if (state.adminFilter === "config") {
    const c = state.pricingConfig;
    const qrSrc = toImgSrc(c.customQrBase64, DEFAULT_QR_SRC);
    return `
      ${tabsHtml}
      <div class="card gap-10">
        <div class="setting-title">Live UPI &amp; Pricing Settings</div>
        <div>
          <label class="field-label">UPI ID</label>
          <input class="input" id="cfgUpiId" value="${escapeHtml(c.upiId)}" />
        </div>
        <div>
          <label class="field-label">Payee Name</label>
          <input class="input" id="cfgPayeeName" value="${escapeHtml(c.payeeName)}" />
        </div>
        <div class="seg-row">
          <div>
            <label class="field-label">Offer Price (₹)</label>
            <input class="input" type="number" id="cfgPrice" value="${c.priceInr}" />
          </div>
          <div>
            <label class="field-label">Original Price (₹)</label>
            <input class="input" type="number" id="cfgOrigPrice" value="${c.originalPriceInr}" />
          </div>
        </div>
        <div class="seg-row">
          <div>
            <label class="field-label">Duration (Days)</label>
            <input class="input" type="number" id="cfgDays" value="${c.durationDays}" />
          </div>
          <div>
            <label class="field-label">Support Email</label>
            <input class="input" id="cfgSupportEmail" value="${escapeHtml(c.supportEmail)}" />
          </div>
        </div>
        <div class="qr-box">
          <img id="adminQrPreview" src="${qrSrc}" alt="Current QR" />
          <label class="btn btn-soft btn-sm" for="adminQrPicker">Upload Custom QR Image</label>
          <input id="adminQrPicker" type="file" accept="image/*" class="hidden" />
        </div>
        <button class="btn btn-primary btn-full" id="saveAdminConfigBtn">Save Live Settings</button>
      </div>`;
  }

  const list = state.allPaymentsAdmin.filter((p) => p.status === state.adminFilter);

  return `
    ${tabsHtml}
    ${
      list.length === 0
        ? `<div class="card text-muted text-center">No ${state.adminFilter} payment requests.</div>`
        : list
            .map(
              (r) => `
              <div class="card gap-10">
                <div class="row-between">
                  <div>
                    <div class="setting-title">${escapeHtml(r.userName)}</div>
                    <div class="setting-sub">${escapeHtml(r.userEmail)}</div>
                  </div>
                  <span class="pill ${
                    r.status === "approved"
                      ? "pill-pro"
                      : r.status === "rejected"
                      ? "pill-danger"
                      : "pill-warn"
                  }">₹${r.amountInr} · ${r.durationDays}d</span>
                </div>
                <img class="proof-thumb" src="${toImgSrc(r.proofImageBase64)}" data-zoom-src="${toImgSrc(r.proofImageBase64)}" alt="Payment Proof" />
                ${
                  r.status === "pending"
                    ? `<div class="seg-row">
                         <button class="btn btn-accent" data-approve-req="${escapeHtml(r.id)}">✓ Approve &amp; Activate</button>
                         <button class="btn btn-danger" data-reject-req="${escapeHtml(r.id)}">✕ Reject</button>
                       </div>`
                    : r.rejectionReason
                    ? `<div class="text-muted">Reason: ${escapeHtml(r.rejectionReason)}</div>`
                    : ""
                }
              </div>`
            )
            .join("")
    }`;
}

function renderPaywallModal(quota) {
  const c = state.pricingConfig;
  const qrSrc = toImgSrc(c.customQrBase64, DEFAULT_QR_SRC);
  const upiUri = `upi://pay?pa=${encodeURIComponent(c.upiId)}&pn=${encodeURIComponent(c.payeeName)}&am=${c.priceInr}&cu=INR&tn=${encodeURIComponent("Smart Printable Premium")}`;
  const pending = getLatestPendingPayment();

  return `
    <div class="modal-backdrop" id="paywallBackdrop">
      <div class="modal-sheet">
        <div class="modal-head">
          <h3>Upgrade to Premium ★</h3>
          <button class="btn btn-outline btn-sm" id="closePaywallBtn">✕</button>
        </div>

        ${
          quota.deviceExhausted
            ? `<div class="banner banner-danger">
                 <div class="banner-title">Device Free Trial Exhausted</div>
                 <div>This device already completed its 2 free conversions. Activate Premium for unlimited conversions!</div>
               </div>`
            : ""
        }

        ${
          pending
            ? `<div class="banner banner-warn">
                 <div class="banner-title">⏳ Payment Under Review</div>
                 <div>Your payment screenshot has been submitted. Our Admin will verify it and activate your Premium shortly (usually within 24 hours).</div>
               </div>`
            : ""
        }

        <div class="banner banner-success">
          <div class="banner-title">Student Exam Offer: ₹${c.priceInr} <s>₹${c.originalPriceInr}</s> for ${c.durationDays} Days</div>
          <div>Unlimited PDF conversions · Multi-PDF merge · Up to ${c.premiumPageLimit} slides per export</div>
        </div>

        <div class="qr-box">
          <div style="color:#0F172A;font-weight:800;font-size:14px;margin-bottom:8px;">Step 1: Pay ₹${c.priceInr} via any UPI App</div>
          <img src="${qrSrc}" alt="UPI QR Code" />
          <div style="color:#334155;font-size:13px;font-weight:700;margin-bottom:10px;">UPI ID: ${escapeHtml(c.upiId)}</div>
          <div class="seg-row">
            <button class="btn btn-soft btn-sm" id="copyUpiBtn">📋 Copy UPI ID</button>
            <a class="btn btn-primary btn-sm" href="${upiUri}">Pay ₹${c.priceInr} Now</a>
          </div>
        </div>

        <div class="card gap-10" style="box-shadow:none;">
          <div class="setting-title">Step 2: Upload Payment Screenshot (UTR Number / Transaction ID)</div>
          <div class="setting-sub">Upload a clear payment screenshot showing the UTR Number / Transaction ID. Our Admin will verify and activate Premium within 24 hours.</div>

          <label class="btn btn-outline btn-full" for="proofFilePicker">
            <span>${state.selectedProofBase64 ? "🔄 Change Payment Screenshot" : "📸 Select Payment Screenshot"}</span>
          </label>
          <input id="proofFilePicker" type="file" accept="image/*" class="hidden" />

          ${
            state.selectedProofBase64
              ? `<img class="proof-thumb" src="${toImgSrc(state.selectedProofBase64)}" alt="Selected Screenshot" />`
              : ""
          }

          <button class="btn btn-accent btn-full" id="submitProofBtn" ${
            !state.selectedProofBase64 || state.isSubmittingPayment ? "disabled" : ""
          }>
            ${state.isSubmittingPayment ? "Submitting Screenshot..." : "Submit Payment Screenshot"}
          </button>
        </div>
      </div>
    </div>`;
}

function renderExportProgressModal() {
  return `
    <div class="modal-backdrop">
      <div class="modal-sheet text-center">
        <h3>Building Printable PDF...</h3>
        <div class="progress-track">
          <div id="exportProgressFill" class="progress-fill" style="width:${state.exportProgress}%"></div>
        </div>
        <div id="exportProgressText" class="text-muted">${escapeHtml(state.exportStatusText)}</div>
      </div>
    </div>`;
}

function renderExportCompleteModal() {
  const s = state.lastExportSummary;
  return `
    <div class="modal-backdrop">
      <div class="modal-sheet text-center">
        <div style="font-size:46px;">✅</div>
        <h3>PDF Ready &amp; Downloaded!</h3>
        <div class="text-muted">
          <strong>${escapeHtml(s.fileName)}</strong><br/>
          ${s.totalSlides} slides fitted cleanly into ${s.totalSheets} A4 sheet(s) · ~${s.avgInkSaved}% ink saved
        </div>
        <a href="${s.downloadUrl}" download="${escapeHtml(s.fileName)}" class="text-muted" style="text-decoration:underline;font-weight:600;">
          Tap here if download didn't start automatically
        </a>
        <button class="btn btn-primary btn-full" id="exportBackHomeBtn">Back to Home</button>
      </div>
    </div>`;
}

function renderInfoModal() {
  return `
    <div class="modal-backdrop" id="infoBackdrop">
      <div class="modal-sheet">
        <div class="modal-head">
          <h3>${escapeHtml(state.infoModal.title)}</h3>
          <button class="btn btn-outline btn-sm" id="closeInfoBtn">✕</button>
        </div>
        <div class="text-muted" style="line-height:1.65;">${state.infoModal.html}</div>
        <button class="btn btn-primary btn-full" id="okInfoBtn">Close</button>
      </div>
    </div>`;
}

function renderZoomModal() {
  return `
    <div class="modal-backdrop" id="zoomBackdrop" style="align-items:center;">
      <div class="modal-sheet" style="max-width:600px;">
        <div class="modal-head">
          <h3>Payment Screenshot</h3>
          <button class="btn btn-outline btn-sm" id="closeZoomBtn">✕</button>
        </div>
        <img src="${state.zoomImageSrc}" style="width:100%;max-height:72vh;object-fit:contain;border-radius:12px;background:#000;" alt="Zoomed Proof" />
      </div>
    </div>`;
}

// --- Event Binding ---
function bindAuthEvents() {
  document.getElementById("googleSignInBtn")?.addEventListener("click", async () => {
    state.authError = "";
    render();
    try {
      await signInWithGoogleWeb();
    } catch (err) {
      state.authError = formatAuthError(err);
      render();
    }
  });
}

function bindAppEvents() {
  // Bottom Nav
  document.querySelectorAll("[data-nav]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.tab = btn.getAttribute("data-nav");
      render();
    });
  });

  // Home events
  document.getElementById("homePdfPicker")?.addEventListener("change", (e) => {
    handlePdfFilesAdded(e.target.files);
    e.target.value = "";
  });
  document.getElementById("openPaywallBtn")?.addEventListener("click", () => {
    state.paywallOpen = true;
    render();
  });
  document.getElementById("homeUpgradeBtn")?.addEventListener("click", () => {
    state.paywallOpen = true;
    render();
  });

  // Step 1 events
  document.getElementById("step1PdfPicker")?.addEventListener("change", (e) => {
    handlePdfFilesAdded(e.target.files);
    e.target.value = "";
  });
  document.querySelectorAll("[data-remove-doc]").forEach((btn) => {
    btn.addEventListener("click", () => removePdfDoc(btn.getAttribute("data-remove-doc")));
  });
  document.getElementById("toStep2Btn")?.addEventListener("click", () => {
    state.step = 2;
    render();
  });

  // Step 2 events
  document.getElementById("selectAllSlidesBtn")?.addEventListener("click", () => {
    state.slides.forEach((s) => (s.selected = true));
    render();
  });
  document.getElementById("deselectAllSlidesBtn")?.addEventListener("click", () => {
    state.slides.forEach((s) => (s.selected = false));
    render();
  });
  document.querySelectorAll("[data-toggle-slide]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const uid = btn.getAttribute("data-toggle-slide");
      const slide = state.slides.find((s) => s.uid === uid);
      if (slide) {
        slide.selected = !slide.selected;
        render();
      }
    });
  });
  document.getElementById("backToStep1Btn")?.addEventListener("click", () => {
    state.step = 1;
    render();
  });
  document.getElementById("toStep3Btn")?.addEventListener("click", () => {
    state.step = 3;
    render();
  });

  // Step 3 events
  document.querySelectorAll("[data-select-preset]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const id = btn.getAttribute("data-select-preset");
      const p = getPresetById(id);
      state.config.presetId = id;
      state.config.orientation = p.defaultOrientation;
      render();
    });
  });
  document.querySelectorAll("[data-orientation]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.config.orientation = btn.getAttribute("data-orientation");
      render();
    });
  });
  document.getElementById("backToStep2Btn")?.addEventListener("click", () => {
    state.step = 2;
    render();
  });
  document.getElementById("toStep4Btn")?.addEventListener("click", () => {
    state.step = 4;
    render();
  });

  // Step 4 events
  document.getElementById("backToStep3Btn")?.addEventListener("click", () => {
    state.step = 3;
    render();
  });
  document.querySelectorAll("[data-preview-mode]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.config.previewMode = btn.getAttribute("data-preview-mode");
      render();
    });
  });
  document.querySelectorAll("[data-color-mode]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.config.colorMode = btn.getAttribute("data-color-mode");
      render();
    });
  });
  document.getElementById("toggleCleanBg")?.addEventListener("change", (e) => {
    state.config.cleanBackground = e.target.checked;
    render();
  });
  document.getElementById("toggleBorders")?.addEventListener("change", (e) => {
    state.config.showBorders = e.target.checked;
    render();
  });
  document.getElementById("buildPdfBtn")?.addEventListener("click", handleExportPdf);
  document.getElementById("exportBackHomeBtn")?.addEventListener("click", resetStudioToHome);

  // Settings events
  document.getElementById("settingsUpgradeBtn")?.addEventListener("click", () => {
    state.paywallOpen = true;
    render();
  });
  document.getElementById("toggleThemeBtn")?.addEventListener("click", () => {
    state.theme = state.theme === "dark" ? "light" : "dark";
    applyTheme();
    render();
  });
  document.getElementById("shareAppBtn")?.addEventListener("click", async () => {
    const shareUrl = window.location.href;
    if (navigator.share) {
      try {
        await navigator.share({
          title: "Smart Printable",
          text: "Convert dark coaching slides to clean white printable PDFs & save 80% Xerox cost!",
          url: shareUrl,
        });
        return;
      } catch (_) {}
    }
    try {
      await navigator.clipboard.writeText(shareUrl);
      showToast("Website link copied to clipboard!");
    } catch (_) {
      showToast(shareUrl);
    }
  });
  document.getElementById("helpSupportBtn")?.addEventListener("click", () => {
    const email = escapeHtml(state.pricingConfig.supportEmail || SUPPORT_EMAIL);
    state.infoModal = {
      title: "Help & Support",
      html: `<p>Need help with PDF conversion or Premium activation?</p><p style="margin-top:8px;">Email us anytime at <strong><a href="mailto:${email}">${email}</a></strong>.</p><p style="margin-top:8px;">Payment screenshots are verified by our Admin within 24 hours.</p>`,
    };
    render();
  });
  document.getElementById("privacyBtn")?.addEventListener("click", () => {
    state.infoModal = {
      title: "Privacy Policy",
      html: `<p><strong>100% On-Device PDF Processing:</strong> Your selected lecture PDFs are processed strictly inside your browser and are never uploaded to any server.</p><p style="margin-top:8px;">Google Sign-In is used only to manage your free trial quota and sync Premium access. Uploaded UPI payment screenshots are stored securely for Admin verification only.</p>`,
    };
    render();
  });
  document.getElementById("termsBtn")?.addEventListener("click", () => {
    state.infoModal = {
      title: "Terms of Service",
      html: `<p>Smart Printable provides 2 free printable PDF conversions per device/account. Unlimited conversions require an active Premium pass.</p><p style="margin-top:8px;">Attempting to bypass free trial limits or uploading fake payment screenshots may result in rejection.</p>`,
    };
    render();
  });
  document.getElementById("refundBtn")?.addEventListener("click", () => {
    const email = escapeHtml(state.pricingConfig.supportEmail || SUPPORT_EMAIL);
    state.infoModal = {
      title: "Refund Policy",
      html: `<p>Premium passes are manually verified via UPI payment screenshot and activated within 24 hours.</p><p style="margin-top:8px;">If you accidentally paid twice or face an activation issue, contact <strong>${email}</strong> with your payment screenshot for prompt resolution.</p>`,
    };
    render();
  });
  document.getElementById("signOutBtn")?.addEventListener("click", async () => {
    await signOutWeb();
    showToast("Signed out.");
  });

  // Paywall events
  document.getElementById("closePaywallBtn")?.addEventListener("click", () => {
    state.paywallOpen = false;
    render();
  });
  document.getElementById("copyUpiBtn")?.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(state.pricingConfig.upiId);
      showToast("UPI ID copied!");
    } catch (_) {
      showToast(state.pricingConfig.upiId);
    }
  });
  document.getElementById("proofFilePicker")?.addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      state.selectedProofBase64 = await compressImageFileToRawBase64(file, 720, 235000);
      showToast("Screenshot selected! Tap Submit to send for verification.");
      render();
    } catch (err) {
      showToast(err?.message || "Could not process screenshot.");
    }
  });
  document.getElementById("submitProofBtn")?.addEventListener("click", async () => {
    if (!state.selectedProofBase64 || state.isSubmittingPayment) return;
    state.isSubmittingPayment = true;
    render();
    try {
      await submitPaymentScreenshot({
        user: state.user,
        pricingConfig: state.pricingConfig,
        proofImageBase64: state.selectedProofBase64,
      });
      state.selectedProofBase64 = "";
      state.paywallOpen = false;
      showToast("Screenshot submitted! Admin will activate Premium within 24 hours.");
    } catch (err) {
      console.error(err);
      showToast(err?.message || "Could not submit payment screenshot.");
    } finally {
      state.isSubmittingPayment = false;
      render();
    }
  });

  // Info / Zoom modal close
  document.getElementById("closeInfoBtn")?.addEventListener("click", () => {
    state.infoModal = null;
    render();
  });
  document.getElementById("okInfoBtn")?.addEventListener("click", () => {
    state.infoModal = null;
    render();
  });
  document.getElementById("closeZoomBtn")?.addEventListener("click", () => {
    state.zoomImageSrc = "";
    render();
  });
  document.querySelectorAll("[data-zoom-src]").forEach((img) => {
    img.addEventListener("click", () => {
      state.zoomImageSrc = img.getAttribute("data-zoom-src");
      render();
    });
  });

  // Admin events
  document.querySelectorAll("[data-admin-tab]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.adminFilter = btn.getAttribute("data-admin-tab");
      render();
    });
  });
  document.querySelectorAll("[data-approve-req]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const id = btn.getAttribute("data-approve-req");
      const req = state.allPaymentsAdmin.find((r) => r.id === id);
      if (!req) return;
      btn.disabled = true;
      try {
        await approvePaymentRequestAdmin(req);
        showToast(`Approved! Premium activated for ${req.userName}.`);
      } catch (err) {
        showToast(err?.message || "Approve failed.");
        btn.disabled = false;
      }
    });
  });
  document.querySelectorAll("[data-reject-req]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const id = btn.getAttribute("data-reject-req");
      const req = state.allPaymentsAdmin.find((r) => r.id === id);
      if (!req) return;
      const reason = window.prompt("Optional rejection note:", "Payment screenshot unclear or not received.");
      if (reason === null) return;
      btn.disabled = true;
      try {
        await rejectPaymentRequestAdmin(req, reason);
        showToast("Request rejected.");
      } catch (err) {
        showToast(err?.message || "Reject failed.");
        btn.disabled = false;
      }
    });
  });
  document.getElementById("adminQrPicker")?.addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const b64 = await compressImageFileToRawBase64(file, 600, 230000);
      state.pricingConfig = { ...state.pricingConfig, customQrBase64: b64 };
      const prev = document.getElementById("adminQrPreview");
      if (prev) prev.src = toImgSrc(b64);
      showToast("QR selected! Tap Save Live Settings to apply.");
    } catch (err) {
      showToast(err?.message || "Could not load QR image.");
    }
  });
  document.getElementById("saveAdminConfigBtn")?.addEventListener("click", async () => {
    try {
      await savePricingConfigAdmin({
        ...state.pricingConfig,
        upiId: document.getElementById("cfgUpiId")?.value,
        payeeName: document.getElementById("cfgPayeeName")?.value,
        priceInr: document.getElementById("cfgPrice")?.value,
        originalPriceInr: document.getElementById("cfgOrigPrice")?.value,
        durationDays: document.getElementById("cfgDays")?.value,
        supportEmail: document.getElementById("cfgSupportEmail")?.value,
      });
      showToast("Live Pricing & QR updated for all users!");
    } catch (err) {
      showToast(err?.message || "Failed to save settings.");
    }
  });
}

boot();

// Smart Printable — Firebase Auth + Firestore Realtime Client (Synced with Android App)
import { initializeApp } from "https://www.gstatic.com/firebasejs/11.1.0/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut,
  onAuthStateChanged,
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-auth.js";
import {
  getFirestore,
  doc,
  collection,
  getDoc,
  setDoc,
  updateDoc,
  query,
  where,
  onSnapshot,
  runTransaction,
  serverTimestamp,
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-firestore.js";

export const ADMIN_EMAIL = "smartprintableofficial@gmail.com";
export const SUPPORT_EMAIL = "smartprintableofficial@gmail.com";
export const DEFAULT_FREE_CONVERSIONS = 2;

export const DEFAULT_PRICING_CONFIG = {
  upiId: "6000309468@superyes",
  payeeName: "Smart Printable",
  priceInr: 25,
  originalPriceInr: 199,
  durationDays: 30,
  freePageLimit: 100,
  premiumPageLimit: 600,
  supportEmail: SUPPORT_EMAIL,
  customQrBase64: "",
};

const FIREBASE_CONFIG = {
  apiKey: "AIzaSyCu4iMRpUij5Q7Izu1apgsbZlgvUeCewSE",
  authDomain: "gen-lang-client-0906002706.firebaseapp.com",
  projectId: "gen-lang-client-0906002706",
  storageBucket: "gen-lang-client-0906002706.firebasestorage.app",
  messagingSenderId: "299575368430",
  appId: "1:299575368430:android:1a82ca17377b449ebd31ff",
};

const FIRESTORE_DATABASE_ID =
  "ai-studio-android-smartpri-c2eb1555-6f20-4b03-96ab-5dff993cb3c5";

const app = initializeApp(FIREBASE_CONFIG);
export const auth = getAuth(app);
export const db = getFirestore(app, FIRESTORE_DATABASE_ID);
const googleProvider = new GoogleAuthProvider();
googleProvider.setCustomParameters({ prompt: "select_account" });

export function normalizePricingConfig(raw) {
  const merged = { ...DEFAULT_PRICING_CONFIG, ...(raw || {}) };
  const cleanedEmail = String(merged.supportEmail || "").trim();
  const isLegacy =
    !cleanedEmail ||
    cleanedEmail.toLowerCase() === "digitaltoprintable@gmail.com" ||
    cleanedEmail.toLowerCase() === "saifulofficial607@gmail.com";
  merged.supportEmail = isLegacy ? SUPPORT_EMAIL : cleanedEmail;
  merged.priceInr = Math.max(1, Math.min(9999, parseInt(merged.priceInr, 10) || 25));
  merged.originalPriceInr = Math.max(1, Math.min(9999, parseInt(merged.originalPriceInr, 10) || 199));
  merged.durationDays = Math.max(1, Math.min(365, parseInt(merged.durationDays, 10) || 30));
  merged.freePageLimit = Math.max(1, Math.min(1000, parseInt(merged.freePageLimit, 10) || 100));
  merged.premiumPageLimit = Math.max(1, Math.min(2000, parseInt(merged.premiumPageLimit, 10) || 600));
  return merged;
}

export function computeEffectiveFreeConversionsLeft(accountFreeLeft, deviceFreeUsed) {
  const deviceLeft = Math.max(0, DEFAULT_FREE_CONVERSIONS - (deviceFreeUsed || 0));
  return Math.min(Math.max(0, accountFreeLeft || 0), deviceLeft);
}

export function hasActivePremium(userAccount) {
  return Boolean(userAccount && Number(userAccount.premiumUntilMs || 0) > Date.now());
}

export function getRemainingPremiumDays(userAccount) {
  if (!userAccount) return 0;
  const diff = Number(userAccount.premiumUntilMs || 0) - Date.now();
  if (diff <= 0) return 0;
  return Math.max(1, Math.ceil(diff / 86400000));
}

/**
 * Computes a deterministic 64-char SHA-256 hex device fingerprint so switching Gmail accounts
 * in the same phone browser shares the 2-free-conversion device limit.
 */
export async function computeBrowserDeviceHash() {
  let canvasSig = "";
  try {
    const c = document.createElement("canvas");
    c.width = 180;
    c.height = 40;
    const ctx = c.getContext("2d");
    ctx.textBaseline = "top";
    ctx.font = "14px Arial, sans-serif";
    ctx.fillStyle = "#1D4ED8";
    ctx.fillRect(4, 4, 40, 20);
    ctx.fillStyle = "#0F172A";
    ctx.fillText("SmartPrintable#v1", 8, 10);
    canvasSig = c.toDataURL().slice(-64);
  } catch (_) {
    canvasSig = "no-canvas";
  }

  const tz = (() => {
    try {
      return Intl.DateTimeFormat().resolvedOptions().timeZone || "";
    } catch (_) {
      return "";
    }
  })();

  const raw = [
    "smart-printable-web-device-v1",
    screen.width || 0,
    screen.height || 0,
    screen.colorDepth || 0,
    Math.round((window.devicePixelRatio || 1) * 100),
    navigator.hardwareConcurrency || 0,
    navigator.maxTouchPoints || 0,
    navigator.platform || "",
    navigator.language || "",
    tz,
    canvasSig,
  ].join("|");

  if (window.crypto && window.crypto.subtle) {
    const encoded = new TextEncoder().encode(raw);
    const digest = await window.crypto.subtle.digest("SHA-256", encoded);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("");
  }

  // Deterministic pure-JS fallback producing exact 64 hex chars
  let h1 = 0x811c9dc5;
  let h2 = 0x9e3779b9;
  for (let i = 0; i < raw.length; i++) {
    h1 = Math.imul(h1 ^ raw.charCodeAt(i), 0x01000193);
    h2 = Math.imul(h2 ^ (raw.charCodeAt(i) + i), 0x85ebca6b);
  }
  const part = (n) => (n >>> 0).toString(16).padStart(8, "0");
  return (part(h1) + part(h2) + part(h1 ^ h2) + part(h1 + h2)).repeat(2).slice(0, 64);
}

export async function completePendingRedirectSignIn() {
  try {
    await getRedirectResult(auth);
  } catch (err) {
    console.warn("Redirect sign-in note:", err?.code || err?.message);
    return err;
  }
  return null;
}

export async function signInWithGoogleWeb() {
  try {
    await signInWithPopup(auth, googleProvider);
  } catch (err) {
    const code = err?.code || "";
    if (
      code === "auth/popup-blocked" ||
      code === "auth/operation-not-supported-in-this-environment"
    ) {
      await signInWithRedirect(auth, googleProvider);
      return;
    }
    throw err;
  }
}

export async function signOutWeb() {
  await signOut(auth);
}

export function subscribeAuth(callback) {
  return onAuthStateChanged(auth, callback);
}

export async function checkIsAdminUser(user) {
  if (!user) return false;
  if (
    user.email &&
    user.email.toLowerCase() === ADMIN_EMAIL.toLowerCase() &&
    user.emailVerified
  ) {
    return true;
  }
  try {
    const snap = await getDoc(doc(db, "admins", user.uid));
    return snap.exists();
  } catch (_) {
    return false;
  }
}

export async function ensureUserAccountDoc(user) {
  const userRef = doc(db, "users", user.uid);
  const snap = await getDoc(userRef);
  const safeEmail = String(user.email || "").trim().slice(0, 160);
  const safeName = String(user.displayName || "Student").trim().slice(0, 100) || "Student";

  if (!snap.exists()) {
    await setDoc(userRef, {
      userId: user.uid,
      email: safeEmail,
      displayName: safeName,
      freeConversionsLeft: DEFAULT_FREE_CONVERSIONS,
      totalConversions: 0,
      premiumUntilMs: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } else {
    const data = snap.data();
    if (data.displayName !== safeName || data.email !== safeEmail) {
      await updateDoc(userRef, {
        displayName: safeName,
        email: safeEmail,
        updatedAt: serverTimestamp(),
      });
    }
  }
}

export function observeUserAccount(uid, onData, onError) {
  return onSnapshot(
    doc(db, "users", uid),
    (snap) => {
      onData(snap.exists() ? { id: snap.id, ...snap.data() } : null);
    },
    (err) => onError && onError(err)
  );
}

export function observeDeviceQuota(deviceHash, onData, onError) {
  return onSnapshot(
    doc(db, "devices", deviceHash),
    (snap) => {
      onData(snap.exists() ? { id: snap.id, ...snap.data() } : null);
    },
    (err) => onError && onError(err)
  );
}

export function observePricingConfig(onData, onError) {
  return onSnapshot(
    doc(db, "appConfig", "pricing"),
    (snap) => {
      onData(normalizePricingConfig(snap.exists() ? snap.data() : null));
    },
    (err) => {
      onData(normalizePricingConfig(null));
      if (onError) onError(err);
    }
  );
}

export function observeMyPaymentRequests(uid, onData, onError) {
  const q = query(collection(db, "paymentRequests"), where("userId", "==", uid));
  return onSnapshot(
    q,
    (snap) => {
      const items = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
      onData(items);
    },
    (err) => onError && onError(err)
  );
}

export function observeAllPaymentRequestsAdmin(onData, onError) {
  return onSnapshot(
    collection(db, "paymentRequests"),
    (snap) => {
      const items = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.createdAt?.toMillis?.() || 0) - (a.createdAt?.toMillis?.() || 0));
      onData(items);
    },
    (err) => onError && onError(err)
  );
}

/**
 * Atomically consumes 1 conversion credit across Account + Device (blocks multi-Gmail farming,
 * never restricts active Premium users). Strictly mirrors firestore.rules!
 */
export async function consumeConversionCredit(uid, deviceHash) {
  const userRef = doc(db, "users", uid);
  const deviceRef = doc(db, "devices", deviceHash);

  return runTransaction(db, async (tx) => {
    const userSnap = await tx.get(userRef);
    if (!userSnap.exists()) {
      throw new Error("Account not initialized yet. Please retry.");
    }
    const u = userSnap.data();
    const isPremium = Number(u.premiumUntilMs || 0) > Date.now();
    const total = Number(u.totalConversions || 0);

    if (isPremium) {
      tx.update(userRef, {
        totalConversions: total + 1,
        updatedAt: serverTimestamp(),
      });
      return { usedPremium: true };
    }

    const accountLeft = Number(u.freeConversionsLeft || 0);
    const deviceSnap = await tx.get(deviceRef);
    const deviceUsed = deviceSnap.exists() ? Number(deviceSnap.data().freeConversionsUsed || 0) : 0;

    if (accountLeft <= 0 || deviceUsed >= DEFAULT_FREE_CONVERSIONS) {
      const err = new Error("QUOTA_EXCEEDED");
      err.code = "QUOTA_EXCEEDED";
      throw err;
    }

    tx.update(userRef, {
      freeConversionsLeft: accountLeft - 1,
      totalConversions: total + 1,
      updatedAt: serverTimestamp(),
    });

    if (deviceSnap.exists()) {
      tx.update(deviceRef, {
        freeConversionsUsed: deviceUsed + 1,
        lastUid: uid,
        updatedAt: serverTimestamp(),
      });
    } else {
      tx.set(deviceRef, {
        deviceHash,
        freeConversionsUsed: 1,
        firstUid: uid,
        lastUid: uid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }

    return { usedPremium: false };
  });
}

export async function submitPaymentScreenshot({ user, pricingConfig, proofImageBase64 }) {
  const rand = Math.random().toString(36).slice(2, 8);
  const requestId = `pay_${Date.now()}_${rand}`;
  const reqRef = doc(db, "paymentRequests", requestId);

  await setDoc(reqRef, {
    userId: user.uid,
    userEmail: String(user.email || "").trim().slice(0, 160),
    userName: String(user.displayName || "Student").trim().slice(0, 100) || "Student",
    amountInr: Math.max(1, Math.min(10000, parseInt(pricingConfig.priceInr, 10) || 25)),
    durationDays: Math.max(1, Math.min(365, parseInt(pricingConfig.durationDays, 10) || 30)),
    proofImageBase64,
    status: "pending",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  return requestId;
}

export async function approvePaymentRequestAdmin(req) {
  const reqRef = doc(db, "paymentRequests", req.id);
  const userRef = doc(db, "users", req.userId);
  const durationMs = Math.max(1, parseInt(req.durationDays, 10) || 30) * 86400000;

  await runTransaction(db, async (tx) => {
    const userSnap = await tx.get(userRef);
    const existingUntil = userSnap.exists() ? Number(userSnap.data().premiumUntilMs || 0) : 0;
    const baseMs = Math.max(existingUntil, Date.now());
    const nextPremiumUntilMs = baseMs + durationMs;

    tx.update(reqRef, {
      status: "approved",
      rejectionReason: "",
      decidedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });

    if (userSnap.exists()) {
      tx.update(userRef, {
        premiumUntilMs: nextPremiumUntilMs,
        updatedAt: serverTimestamp(),
      });
    }
  });
}

export async function rejectPaymentRequestAdmin(req, reason = "Payment proof unclear or not received.") {
  const reqRef = doc(db, "paymentRequests", req.id);
  await updateDoc(reqRef, {
    status: "rejected",
    rejectionReason: String(reason || "").trim().slice(0, 200),
    decidedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function savePricingConfigAdmin(config) {
  const ref = doc(db, "appConfig", "pricing");
  const payload = {
    upiId: String(config.upiId || "").trim().slice(0, 100),
    payeeName: (String(config.payeeName || "").trim() || "Smart Printable").slice(0, 60),
    priceInr: Math.max(1, Math.min(9999, parseInt(config.priceInr, 10) || 25)),
    originalPriceInr: Math.max(1, Math.min(9999, parseInt(config.originalPriceInr, 10) || 199)),
    durationDays: Math.max(1, Math.min(365, parseInt(config.durationDays, 10) || 30)),
    freePageLimit: Math.max(1, Math.min(1000, parseInt(config.freePageLimit, 10) || 100)),
    premiumPageLimit: Math.max(1, Math.min(2000, parseInt(config.premiumPageLimit, 10) || 600)),
    supportEmail: (String(config.supportEmail || "").trim() || SUPPORT_EMAIL).slice(0, 120),
    updatedAt: serverTimestamp(),
  };
  if (config.customQrBase64 && config.customQrBase64.trim().length > 0) {
    payload.customQrBase64 = config.customQrBase64.trim().slice(0, 260000);
  }
  await setDoc(ref, payload);
}

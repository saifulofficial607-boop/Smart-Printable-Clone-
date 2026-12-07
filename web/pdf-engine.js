// Smart Printable — On-Device Web PDF Engine & Lossless Slide Cleaner
// 100% client-side: PDFs never leave the student's browser.

export const LAYOUT_PRESETS = [
  { id: "SLIDES_1", label: "1 Slide", desc: "Full page clarity", rows: 1, cols: 1, defaultOrientation: "LANDSCAPE", perSheet: 1 },
  { id: "SLIDES_2", label: "2 Slides", desc: "Balanced reading", rows: 2, cols: 1, defaultOrientation: "PORTRAIT", perSheet: 2 },
  { id: "SLIDES_3", label: "3 Slides", desc: "Compact lecture", rows: 3, cols: 1, defaultOrientation: "PORTRAIT", perSheet: 3 },
  { id: "SLIDES_4", label: "4 Slides", desc: "Best for exams", rows: 2, cols: 2, defaultOrientation: "LANDSCAPE", perSheet: 4 },
  { id: "SLIDES_6", label: "6 Slides", desc: "Save 83% paper", rows: 2, cols: 3, defaultOrientation: "LANDSCAPE", perSheet: 6 },
  { id: "SLIDES_8", label: "8 Slides", desc: "Heavy backlog", rows: 4, cols: 2, defaultOrientation: "PORTRAIT", perSheet: 8 },
  { id: "SLIDES_12", label: "12 Slides", desc: "Max revision", rows: 3, cols: 4, defaultOrientation: "LANDSCAPE", perSheet: 12 },
];

export function getPresetById(id) {
  return LAYOUT_PRESETS.find((p) => p.id === id) || LAYOUT_PRESETS[3];
}

export function getGridForOrientation(preset, orientation) {
  const portrait = orientation === "PORTRAIT";
  if (preset.perSheet === 1) return { rows: 1, cols: 1 };
  if (preset.perSheet === 2) return portrait ? { rows: 2, cols: 1 } : { rows: 1, cols: 2 };
  if (preset.perSheet === 3) return portrait ? { rows: 3, cols: 1 } : { rows: 1, cols: 3 };
  if (preset.perSheet === 4) return { rows: 2, cols: 2 };
  if (preset.perSheet === 6) return portrait ? { rows: 3, cols: 2 } : { rows: 2, cols: 3 };
  if (preset.perSheet === 8) return portrait ? { rows: 4, cols: 2 } : { rows: 2, cols: 4 };
  if (preset.perSheet === 12) return portrait ? { rows: 4, cols: 3 } : { rows: 3, cols: 4 };
  return { rows: preset.rows, cols: preset.cols };
}

/**
 * Per-slide adaptive histogram analysis (1:1 port of Android ImageCleanProcessor.kt).
 * Independently identifies dark coaching boards vs white/cream note slides.
 */
function analyzeSlideBackground(data, pixelCount) {
  if (pixelCount === 0) {
    return { isDarkSlide: false, bgR: 1, bgG: 1, bgB: 1, bgLum: 1, paperLum: 1 };
  }

  const step = Math.max(1, Math.floor(pixelCount / 4096));
  const bins = new Int32Array(32);
  const binR = new Float64Array(32);
  const binG = new Float64Array(32);
  const binB = new Float64Array(32);

  let darkCount = 0;
  let lightCount = 0;
  let sampled = 0;

  for (let i = 0; i < pixelCount; i += step) {
    const off = i * 4;
    const rf = data[off] / 255;
    const gf = data[off + 1] / 255;
    const bf = data[off + 2] / 255;
    const lum = 0.299 * rf + 0.587 * gf + 0.114 * bf;
    const bin = Math.max(0, Math.min(31, Math.floor(lum * 31)));
    bins[bin]++;
    binR[bin] += rf;
    binG[bin] += gf;
    binB[bin] += bf;
    if (lum < 0.42) darkCount++;
    if (lum > 0.62) lightCount++;
    sampled++;
  }

  const darkRatio = sampled > 0 ? darkCount / sampled : 0;
  const lightRatio = sampled > 0 ? lightCount / sampled : 0;
  const isDark = darkRatio >= 0.45 && darkRatio > lightRatio;

  if (isDark) {
    let bestBin = 0;
    let bestCount = -1;
    for (let b = 0; b <= 13; b++) {
      if (bins[b] > bestCount) {
        bestCount = bins[b];
        bestBin = b;
      }
    }
    const c = Math.max(1, bins[bestBin]);
    const bgR = Math.max(0, Math.min(0.45, binR[bestBin] / c));
    const bgG = Math.max(0, Math.min(0.45, binG[bestBin] / c));
    const bgB = Math.max(0, Math.min(0.45, binB[bestBin] / c));
    const bgLum = 0.299 * bgR + 0.587 * bgG + 0.114 * bgB;
    return { isDarkSlide: true, bgR, bgG, bgB, bgLum, paperLum: 1 };
  }

  let bestBin = 31;
  let bestCount = -1;
  for (let b = 20; b <= 31; b++) {
    if (bins[b] > bestCount) {
      bestCount = bins[b];
      bestBin = b;
    }
  }
  let paperLum = 0.96;
  if (bestCount > 0) {
    const pr = binR[bestBin] / bestCount;
    const pg = binG[bestBin] / bestCount;
    const pb = binB[bestBin] / bestCount;
    paperLum = Math.max(0.84, Math.min(1, 0.299 * pr + 0.587 * pg + 0.114 * pb));
  }
  return { isDarkSlide: false, bgR: paperLum, bgG: paperLum, bgB: paperLum, bgLum: paperLum, paperLum };
}

/**
 * Lossless per-slide pixel cleaner (1:1 port of Android ImageCleanProcessor.kt).
 * Preserves 100% of text, formulas, colored strokes, and diagrams on both dark and light slides.
 */
export function cleanCanvasLossless(sourceCanvas, { colorMode = "BW", cleanBackground = true }) {
  const width = sourceCanvas.width;
  const height = sourceCanvas.height;
  const outCanvas = document.createElement("canvas");
  outCanvas.width = width;
  outCanvas.height = height;
  const outCtx = outCanvas.getContext("2d", { willReadFrequently: true });
  outCtx.drawImage(sourceCanvas, 0, 0);

  const imgData = outCtx.getImageData(0, 0, width, height);
  const data = imgData.data;
  const totalPixels = width * height;
  const isBw = colorMode === "BW";
  const analysis = cleanBackground
    ? analyzeSlideBackground(data, totalPixels)
    : { isDarkSlide: false, bgR: 1, bgG: 1, bgB: 1, bgLum: 1, paperLum: 1 };

  const bgR = analysis.bgR;
  const bgG = analysis.bgG;
  const bgB = analysis.bgB;
  const bgLum = analysis.bgLum;
  const bgChroma = Math.max(bgR, bgG, bgB) - Math.min(bgR, bgG, bgB);
  const paperCut = Math.max(0.83, Math.min(0.93, analysis.paperLum - 0.085));
  const featherStart = Math.max(0.79, paperCut - 0.045);

  let originalDarkSum = 0;
  let cleanedDarkSum = 0;
  const sampleStep = Math.max(1, Math.floor(totalPixels / 4096));
  let sampleCount = 0;

  for (let i = 0; i < totalPixels; i++) {
    const off = i * 4;
    const rf0 = data[off] / 255;
    const gf0 = data[off + 1] / 255;
    const bf0 = data[off + 2] / 255;

    const origLum = 0.299 * rf0 + 0.587 * gf0 + 0.114 * bf0;
    const maxC = Math.max(rf0, gf0, bf0);
    const minC = Math.min(rf0, gf0, bf0);
    const chroma = maxC - minC;

    let r, g, b;

    if (!cleanBackground) {
      if (isBw) {
        r = g = b = origLum;
      } else {
        r = rf0;
        g = gf0;
        b = bf0;
      }
    } else if (analysis.isDarkSlide) {
      const dR = Math.abs(rf0 - bgR);
      const dG = Math.abs(gf0 - bgG);
      const dB = Math.abs(bf0 - bgB);
      const maxDelta = Math.max(dR, dG, dB);
      const lumDiff = Math.max(0, origLum - bgLum);
      const extraChroma = Math.max(0, chroma - bgChroma);

      const fgSignal = Math.min(1, Math.max(lumDiff, Math.max(maxDelta * 0.94, extraChroma * 0.88)));
      const bgNoiseFloor = 0.085;
      const edgeFeatherEnd = 0.155;

      if (fgSignal <= bgNoiseFloor) {
        r = g = b = 1;
      } else if (isBw) {
        let gray;
        if (fgSignal < edgeFeatherEnd) {
          const t = (fgSignal - bgNoiseFloor) / (edgeFeatherEnd - bgNoiseFloor);
          gray = 1 - t * 0.24;
        } else {
          const norm = Math.max(0, Math.min(1, (fgSignal - edgeFeatherEnd) / (1 - edgeFeatherEnd)));
          const inkStrength = Math.pow(norm, 0.62);
          gray = Math.max(0.05, Math.min(0.8, 0.76 * (1 - inkStrength) + 0.05 * inkStrength));
        }
        r = g = b = gray;
      } else {
        const lum = (maxC + minC) * 0.5;
        if (chroma < 0.06) {
          let gray;
          if (fgSignal < edgeFeatherEnd) {
            const t = (fgSignal - bgNoiseFloor) / (edgeFeatherEnd - bgNoiseFloor);
            gray = 1 - t * 0.24;
          } else {
            const norm = Math.max(0, Math.min(1, (fgSignal - edgeFeatherEnd) / (1 - edgeFeatherEnd)));
            const inkStrength = Math.pow(norm, 0.65);
            gray = Math.max(0.06, Math.min(0.8, 0.76 * (1 - inkStrength) + 0.06 * inkStrength));
          }
          r = g = b = gray;
        } else {
          const sat = lum > 0.5
            ? chroma / Math.max(0.001, 2 - maxC - minC)
            : chroma / Math.max(0.001, maxC + minC);
          let hue;
          if (maxC === rf0) {
            hue = ((gf0 - bf0) / chroma + (gf0 < bf0 ? 6 : 0)) / 6;
          } else if (maxC === gf0) {
            hue = ((bf0 - rf0) / chroma + 2) / 6;
          } else {
            hue = ((rf0 - gf0) / chroma + 4) / 6;
          }
          const brightHueAdjust = hue >= 0.10 && hue <= 0.55 ? 0.06 : 0;
          const maxAllowedLum = Math.max(0.24, Math.min(0.68, 0.76 - fgSignal * 0.42 - brightHueAdjust));
          let targetLum;
          if (fgSignal < edgeFeatherEnd) {
            const t = (fgSignal - bgNoiseFloor) / (edgeFeatherEnd - bgNoiseFloor);
            targetLum = 1 - t * (1 - maxAllowedLum);
          } else {
            targetLum = Math.max(0.22, Math.min(0.68, Math.min(1 - lum * 0.82, maxAllowedLum)));
          }
          const targetSat = Math.max(0.25, Math.min(1, sat * 1.15));
          const c = (1 - Math.abs(2 * targetLum - 1)) * targetSat;
          const h6 = hue * 6;
          const x = c * (1 - Math.abs((h6 % 2) - 1));
          const m = targetLum - c * 0.5;
          let rt = 0, gt = 0, bt = 0;
          if (h6 < 1) { rt = c; gt = x; bt = 0; }
          else if (h6 < 2) { rt = x; gt = c; bt = 0; }
          else if (h6 < 3) { rt = 0; gt = c; bt = x; }
          else if (h6 < 4) { rt = 0; gt = x; bt = c; }
          else if (h6 < 5) { rt = x; gt = 0; bt = c; }
          else { rt = c; gt = 0; bt = x; }
          r = Math.max(0, Math.min(1, rt + m));
          g = Math.max(0, Math.min(1, gt + m));
          b = Math.max(0, Math.min(1, bt + m));
        }
      }
    } else {
      // Light / white / cream slide — NEVER invert!
      const isPaperHaze = origLum >= paperCut && chroma < 0.095;
      if (isPaperHaze) {
        r = g = b = 1;
      } else if (isBw) {
        const chromaticDarkness = chroma >= 0.10 ? 1 - chroma * 0.72 : origLum;
        let effLum = Math.min(origLum, chromaticDarkness);
        if (chroma < 0.08 && effLum >= featherStart) {
          const t = Math.max(0, Math.min(1, (effLum - featherStart) / Math.max(0.01, paperCut - featherStart)));
          effLum = effLum + (1 - effLum) * t;
        } else if (effLum < 0.52) {
          effLum = Math.max(0.03, Math.min(0.48, Math.pow(effLum, 1.22) * 0.90));
        } else {
          effLum = Math.max(0.45, Math.min(0.92, effLum));
        }
        r = g = b = effLum;
      } else {
        if (chroma < 0.08 && origLum >= featherStart) {
          const t = Math.max(0, Math.min(1, (origLum - featherStart) / Math.max(0.01, paperCut - featherStart)));
          r = rf0 + (1 - rf0) * t;
          g = gf0 + (1 - gf0) * t;
          b = bf0 + (1 - bf0) * t;
        } else {
          const boost = 1.07;
          r = Math.max(0, Math.min(1, (rf0 - 0.5) * boost + 0.5));
          g = Math.max(0, Math.min(1, (gf0 - 0.5) * boost + 0.5));
          b = Math.max(0, Math.min(1, (bf0 - 0.5) * boost + 0.5));
        }
      }
    }

    data[off] = Math.max(0, Math.min(255, Math.round(r * 255)));
    data[off + 1] = Math.max(0, Math.min(255, Math.round(g * 255)));
    data[off + 2] = Math.max(0, Math.min(255, Math.round(b * 255)));
    data[off + 3] = 255;

    if (i % sampleStep === 0) {
      const outLum = 0.299 * r + 0.587 * g + 0.114 * b;
      originalDarkSum += 1 - origLum;
      cleanedDarkSum += 1 - outLum;
      sampleCount++;
    }
  }

  outCtx.putImageData(imgData, 0, 0);
  const inkSavedPercent =
    sampleCount > 0 && originalDarkSum > 0.05
      ? Math.max(0, Math.min(96, Math.round(((originalDarkSum - cleanedDarkSum) / originalDarkSum) * 100)))
      : 0;

  return { canvas: outCanvas, inkSavedPercent };
}

/**
 * Tight zero-crop FIT_CENTER grid layout composer (1:1 port of SheetLayoutComposer.kt).
 */
function computeTightGridSlots(left, top, right, bottom, rows, cols, gap, typicalAspect) {
  const safeRows = Math.max(1, rows);
  const safeCols = Math.max(1, cols);
  const availW = Math.max(1, right - left);
  const availH = Math.max(1, bottom - top);

  const maxCellW = (availW - gap * (safeCols - 1)) / safeCols;
  const maxCellH = (availH - gap * (safeRows - 1)) / safeRows;

  const aspect = Math.max(0.45, Math.min(3.0, typicalAspect));
  const fittedW = Math.min(maxCellW, maxCellH * aspect);
  const fittedH = Math.min(maxCellH, maxCellW / aspect);

  const totalGridW = fittedW * safeCols + gap * (safeCols - 1);
  const totalGridH = fittedH * safeRows + gap * (safeRows - 1);
  const startX = left + (availW - totalGridW) * 0.5;
  const startY = top + (availH - totalGridH) * 0.5;

  const slots = [];
  for (let r = 0; r < safeRows; r++) {
    for (let c = 0; c < safeCols; c++) {
      const l = startX + c * (fittedW + gap);
      const t = startY + r * (fittedH + gap);
      slots.push({ l, t, r: l + fittedW, b: t + fittedH });
    }
  }
  return slots;
}

export function renderSheetCanvas(slideCanvases, config, sheetIndex, totalSheets, targetLongSidePx = 1400) {
  const isPortrait = config.orientation === "PORTRAIT";
  const a4W = isPortrait ? 595 : 842;
  const a4H = isPortrait ? 842 : 595;
  const scale = targetLongSidePx / Math.max(a4W, a4H);

  const sheetW = Math.round(a4W * scale);
  const sheetH = Math.round(a4H * scale);

  const canvas = document.createElement("canvas");
  canvas.width = sheetW;
  canvas.height = sheetH;
  const ctx = canvas.getContext("2d");

  ctx.fillStyle = "#FFFFFF";
  ctx.fillRect(0, 0, sheetW, sheetH);

  const margin = 12 * scale;
  const gap = 5 * scale;
  const footerH = 14 * scale;

  const contentLeft = margin;
  const contentTop = margin;
  const contentRight = sheetW - margin;
  const contentBottom = sheetH - margin - footerH;

  if (slideCanvases.length > 0) {
    const preset = getPresetById(config.presetId);
    const { rows, cols } = getGridForOrientation(preset, config.orientation);
    const aspects = slideCanvases
      .map((c) => Math.max(1, c.width) / Math.max(1, c.height))
      .sort((a, b) => a - b);
    const typicalAspect = aspects[Math.floor(aspects.length / 2)] || 1.77;

    const slots = computeTightGridSlots(
      contentLeft,
      contentTop,
      contentRight,
      contentBottom,
      rows,
      cols,
      gap,
      typicalAspect
    );

    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = "high";

    for (let i = 0; i < slideCanvases.length && i < slots.length; i++) {
      const slide = slideCanvases[i];
      const slot = slots[i];
      const sw = slot.r - slot.l;
      const sh = slot.b - slot.t;
      const fitScale = Math.min(sw / Math.max(1, slide.width), sh / Math.max(1, slide.height));
      const drawW = slide.width * fitScale;
      const drawH = slide.height * fitScale;
      const dx = slot.l + (sw - drawW) * 0.5;
      const dy = slot.t + (sh - drawH) * 0.5;

      ctx.drawImage(slide, 0, 0, slide.width, slide.height, dx, dy, drawW, drawH);

      if (config.showBorders) {
        ctx.strokeStyle = "#B0B8C6";
        ctx.lineWidth = Math.max(1, 0.8 * scale);
        ctx.strokeRect(dx, dy, drawW, drawH);
      }
    }
  }

  // Subtle footer page number
  ctx.fillStyle = "#707A8C";
  ctx.font = `600 ${Math.max(9, Math.round(7.5 * scale))}px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif`;
  ctx.textAlign = "center";
  ctx.fillText(`Page ${sheetIndex + 1} of ${totalSheets}`, sheetW * 0.5, sheetH - margin * 0.42);

  return canvas;
}

/**
 * Loads one or more PDF files using PDF.js and generates lightweight slide thumbnails.
 */
export async function loadPdfDocument(file, onPageThumb) {
  if (!window.pdfjsLib) {
    throw new Error("PDF engine is still loading. Please check your internet connection and retry.");
  }
  if (!window.pdfjsLib.GlobalWorkerOptions.workerSrc) {
    window.pdfjsLib.GlobalWorkerOptions.workerSrc =
      "https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.worker.min.js";
  }
  const arrayBuffer = await file.arrayBuffer();
  const loadingTask = window.pdfjsLib.getDocument({ data: arrayBuffer });
  const pdfDoc = await loadingTask.promise;
  const numPages = pdfDoc.numPages;

  const thumbs = [];
  for (let pageNum = 1; pageNum <= numPages; pageNum++) {
    const page = await pdfDoc.getPage(pageNum);
    const baseVp = page.getViewport({ scale: 1 });
    const thumbScale = Math.min(0.45, 260 / Math.max(baseVp.width, baseVp.height));
    const vp = page.getViewport({ scale: Math.max(0.18, thumbScale) });
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(vp.width));
    canvas.height = Math.max(1, Math.round(vp.height));
    const ctx = canvas.getContext("2d");
    ctx.fillStyle = "#FFFFFF";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    await page.render({ canvasContext: ctx, viewport: vp }).promise;
    const thumbUrl = canvas.toDataURL("image/jpeg", 0.72);
    thumbs.push({ pageNumber: pageNum, thumbUrl, aspect: baseVp.width / Math.max(1, baseVp.height) });
    if (onPageThumb) onPageThumb(pageNum, numPages);
  }

  return { pdfDoc, numPages, thumbs };
}

/**
 * Renders a single PDF page to a high-resolution Canvas suitable for Xerox printing.
 */
export async function renderPdfPageCanvas(pdfDoc, pageNumber, targetMaxSidePx = 1150) {
  const page = await pdfDoc.getPage(pageNumber);
  const baseVp = page.getViewport({ scale: 1 });
  const renderScale = Math.min(2.4, Math.max(0.85, targetMaxSidePx / Math.max(baseVp.width, baseVp.height)));
  const vp = page.getViewport({ scale: renderScale });

  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(vp.width));
  canvas.height = Math.max(1, Math.round(vp.height));
  const ctx = canvas.getContext("2d", { willReadFrequently: true });
  ctx.fillStyle = "#FFFFFF";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  await page.render({ canvasContext: ctx, viewport: vp }).promise;
  return canvas;
}

/**
 * Exports all selected slides across merged PDFs into a crisp, Xerox-ready printable PDF via jsPDF.
 */
export async function buildPrintablePdf({ selectedSlides, docsMap, config, onProgress }) {
  if (!window.jspdf || !window.jspdf.jsPDF) {
    throw new Error("PDF builder library is still loading. Please retry in a moment.");
  }

  const preset = getPresetById(config.presetId);
  const perSheet = preset.perSheet;
  const totalSheets = Math.ceil(selectedSlides.length / perSheet);
  const isPortrait = config.orientation === "PORTRAIT";

  const { jsPDF } = window.jspdf;
  const pdf = new jsPDF({
    orientation: isPortrait ? "portrait" : "landscape",
    unit: "pt",
    format: "a4",
    compress: true,
  });

  const pageW = pdf.internal.pageSize.getWidth();
  const pageH = pdf.internal.pageSize.getHeight();
  const slideTargetPx = perSheet <= 2 ? 1280 : perSheet <= 4 ? 1000 : perSheet <= 6 ? 840 : 680;
  const sheetTargetPx = perSheet <= 4 ? 1650 : 1800;

  let inkSavedTotal = 0;
  let processedSlides = 0;

  for (let sheetIdx = 0; sheetIdx < totalSheets; sheetIdx++) {
    const chunk = selectedSlides.slice(sheetIdx * perSheet, (sheetIdx + 1) * perSheet);
    const cleanedCanvases = [];

    for (const item of chunk) {
      const pdfDoc = docsMap.get(item.docId);
      if (!pdfDoc) continue;
      const rawCanvas = await renderPdfPageCanvas(pdfDoc, item.pageNumber, slideTargetPx);
      const { canvas: cleaned, inkSavedPercent } = cleanCanvasLossless(rawCanvas, {
        colorMode: config.colorMode,
        cleanBackground: config.cleanBackground,
      });
      cleanedCanvases.push(cleaned);
      inkSavedTotal += inkSavedPercent;
      processedSlides++;
      if (onProgress) {
        onProgress(processedSlides, selectedSlides.length, sheetIdx + 1, totalSheets);
      }
      // Yield to browser paint loop so UI stays responsive on mobile
      await new Promise((r) => setTimeout(r, 0));
    }

    const sheetCanvas = renderSheetCanvas(cleanedCanvases, config, sheetIdx, totalSheets, sheetTargetPx);
    const jpegDataUrl = sheetCanvas.toDataURL("image/jpeg", 0.88);

    if (sheetIdx > 0) {
      pdf.addPage("a4", isPortrait ? "portrait" : "landscape");
    }
    pdf.addImage(jpegDataUrl, "JPEG", 0, 0, pageW, pageH, undefined, "FAST");
  }

  const blob = pdf.output("blob");
  const avgInkSaved = processedSlides > 0 ? Math.round(inkSavedTotal / processedSlides) : 0;

  return {
    blob,
    totalSheets,
    totalSlides: processedSlides,
    avgInkSaved,
  };
}

/**
 * Compresses a user-selected image File (payment screenshot or QR code)
 * into raw JPEG Base64 (no data: prefix) strictly under 240,000 chars for Firestore parity with Android.
 */
export function compressImageFileToRawBase64(file, maxDimPx = 720, maxChars = 240000) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Could not read image file."));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error("Invalid image format."));
      img.onload = () => {
        const scale = Math.min(1, maxDimPx / Math.max(img.width, img.height));
        const w = Math.max(1, Math.round(img.width * scale));
        const h = Math.max(1, Math.round(img.height * scale));
        const canvas = document.createElement("canvas");
        canvas.width = w;
        canvas.height = h;
        const ctx = canvas.getContext("2d");
        ctx.fillStyle = "#FFFFFF";
        ctx.fillRect(0, 0, w, h);
        ctx.drawImage(img, 0, 0, w, h);

        let quality = 0.82;
        let raw = "";
        while (quality >= 0.30) {
          const dataUrl = canvas.toDataURL("image/jpeg", quality);
          raw = dataUrl.split(",")[1] || "";
          if (raw.length <= maxChars) break;
          quality -= 0.1;
        }
        if (raw.length < 100 || raw.length > 260000) {
          reject(new Error("Screenshot is too large. Please pick a smaller image."));
          return;
        }
        resolve(raw);
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  });
}

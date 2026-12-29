const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;
const { getCurrentWindow } = window.__TAURI__.window;

let installPathEl;
let changePathButton;
let channelSelect;
let optifineCheckbox;
let errorEl;
let noticeEl;
let infoPanelEl;
let installButton;
let installButtonFill;
let buttonLabelEl;
let launchButton;
let logoMarkEl;
let logoTitleEl;
let successSubtitleEl;
let confettiCanvas;

let release = null;
let minecraftDir = null;

// Set while an install-progress event has been received but not yet painted (throttled via rAF,
// see the listener below). onInstallClick clears this before setting the final "Installed"/
// "Retry" label, so a straggling rAF callback from the last progress event can't repaint over it
// after the command has already resolved.
let latestProgress = null;
let progressFramePending = false;

const PHASE_LABEL = {
  downloading: "Downloading",
  installing: "Installing",
};

function showError(message) {
  errorEl.textContent = message;
  errorEl.hidden = false;
}

function clearError() {
  errorEl.hidden = true;
  errorEl.textContent = "";
}

function showNotice(message) {
  noticeEl.textContent = message;
  noticeEl.hidden = false;
}

function setLabel(label) {
  buttonLabelEl.textContent = label;
}

function setProgress(percent) {
  installButton.classList.add("is-progressing");
  installButtonFill.style.width = `${percent}%`;
}

function clearProgress() {
  installButton.classList.remove("is-progressing");
  installButtonFill.style.width = "0%";
}

function setIdle(label, disabled) {
  // Discard any progress event that arrived but hasn't been painted yet, so it can't overwrite
  // this label after the fact once its rAF callback eventually runs.
  latestProgress = null;
  installButton.classList.remove("is-success");
  clearProgress();
  installButton.disabled = disabled;
  setLabel(label);
}

function setInstalled() {
  // Unlike setIdle, this deliberately leaves the fill at 100% (fully covering the dark track)
  // instead of resetting it to 0%, so the bar reads as "complete" rather than snapping back.
  latestProgress = null;
  installButton.classList.add("is-progressing", "is-success");
  installButtonFill.style.width = "100%";
  installButton.disabled = true;
  setLabel("Installed");

  logoMarkEl.textContent = "✅";
  logoMarkEl.classList.add("is-success");
  logoTitleEl.textContent = "READY TO PLAY";
  logoTitleEl.classList.add("is-success");
  successSubtitleEl.hidden = false;

  // Fade out the setup controls (channel/path/OptiFine, and the install button itself) and swap
  // in the launch button, all in the same beat as the logo/title change above.
  infoPanelEl.classList.add("is-fading");
  installButton.classList.add("is-fading");

  launchButton.hidden = false;
  // Force a layout flush before adding the visibility class, so the browser actually animates
  // from opacity: 0 instead of skipping straight to the end state (removing `hidden` and adding
  // a class in the same tick can otherwise be coalesced into one style recalculation).
  void launchButton.offsetWidth;
  launchButton.classList.add("is-visible");

  launchConfettiFromCenter();
}

async function onLaunchClick() {
  clearError();
  launchButton.disabled = true;
  launchButton.textContent = "Launching…";

  try {
    const confirmed = await invoke("launch_minecraft_launcher");

    if (confirmed) {
      launchButton.classList.add("is-launched");
      launchButton.textContent = "Launched";
    } else {
      // The OS accepted the launch request, but the launcher process couldn't be confirmed
      // running within the backend's timeout -- not necessarily a failure (it may just be slow
      // to start), so this stays a neutral note rather than the red error banner.
      launchButton.disabled = false;
      launchButton.textContent = "Launch Minecraft";
      showNotice("Minecraft launcher was started, but couldn't be confirmed running. If nothing opens, try launching it manually.");
    }
  } catch (e) {
    launchButton.disabled = false;
    launchButton.textContent = "Launch Minecraft";
    showError(String(e));
  }
}

// Matches matcha-client's Theme.java palette (matcha greens) plus a couple of warm accents so the
// burst doesn't read as monochrome.
const CONFETTI_COLORS = ["#7cb342", "#9ccc65", "#33691e", "#f2f4f2", "#ffd166"];

function resizeConfettiCanvas() {
  confettiCanvas.width = confettiCanvas.clientWidth * window.devicePixelRatio;
  confettiCanvas.height = confettiCanvas.clientHeight * window.devicePixelRatio;
}

/// Small self-contained particle burst (no external library) fired once on a successful install:
/// pieces launch outward from the center of the window in every direction, decelerate, then fall
/// under gravity, and the canvas clears itself once every particle has drifted past the bottom.
function launchConfettiFromCenter() {
  resizeConfettiCanvas();
  const ctx = confettiCanvas.getContext("2d");
  const dpr = window.devicePixelRatio;
  const width = confettiCanvas.clientWidth;
  const height = confettiCanvas.clientHeight;
  const originX = width / 2;
  const originY = height / 2;

  const particles = Array.from({ length: 160 }, () => {
    const angle = Math.random() * Math.PI * 2;
    const speed = 3 + Math.random() * 7;

    return {
      x: originX,
      y: originY,
      size: 4 + Math.random() * 5,
      color: CONFETTI_COLORS[Math.floor(Math.random() * CONFETTI_COLORS.length)],
      vx: Math.cos(angle) * speed,
      vy: Math.sin(angle) * speed,
      rotation: Math.random() * Math.PI * 2,
      vr: (Math.random() - 0.5) * 0.3,
    };
  });

  let frame;

  const tick = () => {
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, width, height);

    let anyOnScreen = false;

    for (const p of particles) {
      p.x += p.vx;
      p.y += p.vy;
      p.vx *= 0.98;
      p.vy = p.vy * 0.98 + 0.15;
      p.rotation += p.vr;

      if (p.y < height + 20) anyOnScreen = true;

      ctx.save();
      ctx.translate(p.x, p.y);
      ctx.rotate(p.rotation);
      ctx.fillStyle = p.color;
      ctx.fillRect(-p.size / 2, -p.size / 4, p.size, p.size / 2);
      ctx.restore();
    }

    if (anyOnScreen) {
      frame = requestAnimationFrame(tick);
    } else {
      ctx.clearRect(0, 0, width, height);
    }
  };

  cancelAnimationFrame(frame);
  tick();
}

async function loadChannelAvailability() {
  try {
    const availability = await invoke("check_channel_availability");

    const releaseOption = channelSelect.querySelector('option[value="release"]');
    const prereleaseOption = channelSelect.querySelector('option[value="prerelease"]');
    releaseOption.disabled = !availability.hasRelease;
    prereleaseOption.disabled = !availability.hasPrerelease;

    // Default to Release when one exists, otherwise fall back to Pre-release.
    channelSelect.value = availability.hasRelease ? "release" : "prerelease";
  } catch (e) {
    showError(String(e));
  }
}

async function loadRelease() {
  clearError();
  setIdle("Loading…", true);

  try {
    const channel = channelSelect.value === "prerelease" ? "prerelease" : "release";
    release = await invoke("check_release", { channel });
    setIdle("Install", false);
  } catch (e) {
    release = null;
    showError(String(e));
    setIdle("Retry", false);
  }
}

async function onInstallClick() {
  if (!release || !minecraftDir) {
    await loadRelease();
    return;
  }

  clearError();
  installButton.disabled = true;
  setProgress(0);
  setLabel(`${PHASE_LABEL.downloading}… 0%`);

  try {
    await invoke("install_client", {
      minecraftDir,
      release,
      installOptifine: optifineCheckbox.checked,
    });
    setInstalled();
  } catch (e) {
    setIdle("Retry", false);
    showError(String(e));
  }
}

async function onChangePathClick() {
  const chosen = await invoke("choose_minecraft_dir", { current: minecraftDir });

  if (chosen) {
    minecraftDir = chosen;
    installPathEl.textContent = minecraftDir;
    installPathEl.title = minecraftDir;
  }
}

window.addEventListener("DOMContentLoaded", async () => {
  installPathEl = document.querySelector("#install-path");
  changePathButton = document.querySelector("#change-path-button");
  channelSelect = document.querySelector("#channel-select");
  optifineCheckbox = document.querySelector("#optifine-checkbox");
  errorEl = document.querySelector("#error");
  noticeEl = document.querySelector("#notice");
  infoPanelEl = document.querySelector("#info-panel");
  installButton = document.querySelector("#install-button");
  installButtonFill = document.querySelector("#install-button-fill");
  buttonLabelEl = document.querySelector("#button-label");
  launchButton = document.querySelector("#launch-button");
  logoMarkEl = document.querySelector("#logo-mark");
  logoTitleEl = document.querySelector("#logo-title");
  successSubtitleEl = document.querySelector("#success-subtitle");
  confettiCanvas = document.querySelector("#confetti-canvas");

  installButton.onclick = onInstallClick;
  launchButton.onclick = onLaunchClick;
  changePathButton.onclick = onChangePathClick;
  channelSelect.onchange = loadRelease;
  window.addEventListener("resize", resizeConfettiCanvas);
  resizeConfettiCanvas();

  const appWindow = getCurrentWindow();
  document.querySelector("#minimize-button").onclick = () => appWindow.minimize();
  document.querySelector("#close-button").onclick = () => appWindow.close();

  // The backend can emit far more progress events per second than the webview actually paints
  // (each 64KB chunk of a small download fires one), so without throttling, dozens of updates
  // land in the same animation frame and only the last one before paint is ever visible. Keep
  // just the latest payload and apply it once per rAF tick instead of on every event.
  const applyLatestProgress = () => {
    progressFramePending = false;
    if (!latestProgress) return;
    const { phase, percent } = latestProgress;
    setProgress(percent);
    setLabel(`${PHASE_LABEL[phase]}… ${percent}%`);
  };

  listen("install-progress", (event) => {
    latestProgress = event.payload;
    if (!progressFramePending) {
      progressFramePending = true;
      requestAnimationFrame(applyLatestProgress);
    }
  });

  try {
    minecraftDir = await invoke("default_minecraft_dir");
    installPathEl.textContent = minecraftDir;
    installPathEl.title = minecraftDir;
  } catch (e) {
    showError(String(e));
  }

  await loadChannelAvailability();
  await loadRelease();
});

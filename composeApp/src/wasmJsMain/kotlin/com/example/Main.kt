@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalWasmJsInterop::class)

package com.example

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.example.audio.WebParlorSoundEngine
import com.example.data.BrowserParlorStorage
import com.example.viewmodel.ParlorViewModel
import kotlin.js.ExperimentalWasmJsInterop

private fun jsHideLoader(): Unit = js(
    """
    (() => {
        const el = document.getElementById('parlor-loader');
        if (el) {
            el.classList.add('hidden');
            setTimeout(() => { if (el.parentNode) el.parentNode.removeChild(el); }, 400);
        }
    })()
    """
)

private fun jsAddVisibilityListener(onChange: (Boolean) -> Unit): Unit = js(
    """
    (() => {
        document.addEventListener('visibilitychange', () => {
            onChange(!document.hidden);
        });
    })()
    """
)

private fun jsAddUnlockListeners(onUnlock: () -> Unit): Unit = js(
    """
    (() => {
        const handler = () => { onUnlock(); };
        window.addEventListener('pointerdown', handler, { passive: true });
        window.addEventListener('keydown', handler, { passive: true });
    })()
    """
)

/**
 * Prevents stylus (S-Pen) hover/tap gestures from shifting or scrolling the browser viewport
 * while letting real pen/touch/mouse taps and piece drags pass through normally.
 */
private fun jsInstallStylusViewportGuards(): Unit = js(
    """
    (() => {
        const injectIntoShadow = (shadow) => {
            if (!shadow || shadow.getElementById('parlor-stylus-guard-style')) return;
            const style = document.createElement('style');
            style.id = 'parlor-stylus-guard-style';
            style.textContent = `
                :host, *, canvas {
                    touch-action: none !important;
                    overscroll-behavior: none !important;
                    -webkit-user-select: none !important;
                    user-select: none !important;
                    -webkit-touch-callout: none !important;
                    -webkit-tap-highlight-color: transparent !important;
                }
            `;
            shadow.appendChild(style);
        };

        const hardenCanvas = (scope) => {
            if (!scope || !scope.querySelectorAll) return;
            const canvases = scope.querySelectorAll('canvas');
            for (let i = 0; i < canvases.length; i++) {
                canvases[i].draggable = false;
                canvases[i].style.setProperty('touch-action', 'none', 'important');
                canvases[i].style.setProperty('overscroll-behavior', 'none', 'important');
            }
        };

        const applyShadowStyles = () => {
            const root = document.getElementById('compose-root');
            if (!root) return false;
            let found = false;
            hardenCanvas(root);
            if (root.shadowRoot) {
                injectIntoShadow(root.shadowRoot);
                hardenCanvas(root.shadowRoot);
                found = true;
            }
            const nodes = root.querySelectorAll('*');
            for (let i = 0; i < nodes.length; i++) {
                if (nodes[i].shadowRoot) {
                    injectIntoShadow(nodes[i].shadowRoot);
                    hardenCanvas(nodes[i].shadowRoot);
                    found = true;
                }
            }
            return found || root.querySelector('canvas') !== null;
        };

        if (!applyShadowStyles()) {
            let tries = 0;
            const timer = setInterval(() => {
                if (applyShadowStyles() || ++tries > 30) {
                    clearInterval(timer);
                }
            }, 100);
        }
        setTimeout(applyShadowStyles, 500);

        const activePenIds = new Set();
        window.addEventListener('pointerdown', (e) => {
            if (e.pointerType === 'pen') {
                activePenIds.add(e.pointerId);
            }
        }, { capture: true, passive: true });
        window.addEventListener('pointermove', (e) => {
            if (e.pointerType === 'pen' && !activePenIds.has(e.pointerId)) {
                e.stopImmediatePropagation();
                if (e.cancelable) e.preventDefault();
            }
        }, { capture: true, passive: false });
        const clearPenId = (e) => {
            if (e.pointerType === 'pen') {
                activePenIds.delete(e.pointerId);
            }
        };
        window.addEventListener('pointerup', clearPenId, { capture: true, passive: true });
        window.addEventListener('pointercancel', clearPenId, { capture: true, passive: true });
        window.addEventListener('blur', () => activePenIds.clear(), { passive: true });

        const preventPenDefault = (e) => {
            if (e.pointerType === 'pen' && e.cancelable) {
                e.preventDefault();
            }
        };
        const root = document.getElementById('compose-root') || window;
        root.addEventListener('pointerdown', preventPenDefault, { passive: false });
        root.addEventListener('pointermove', preventPenDefault, { passive: false });
        root.addEventListener('pointerup', preventPenDefault, { passive: false });
        root.addEventListener('dragstart', (e) => {
            if (e.cancelable) e.preventDefault();
        }, { passive: false });
        root.addEventListener('touchmove', (e) => {
            if (e.cancelable) e.preventDefault();
        }, { passive: false });
        window.addEventListener('scroll', () => {
            if (window.scrollX !== 0 || window.scrollY !== 0) {
                window.scrollTo(0, 0);
            }
        }, { passive: true });
    })()
    """
)

fun main() {
    val storage = BrowserParlorStorage()
    val soundEngine = WebParlorSoundEngine()
    val viewModel = ParlorViewModel(
        storage = storage,
        soundEngine = soundEngine
    )

    jsAddVisibilityListener { visible ->
        viewModel.onAppForegroundChanged(visible)
    }
    jsAddUnlockListeners {
        soundEngine.unlockAudio()
    }

    ComposeViewport(viewportContainerId = "compose-root") {
        LaunchedEffect(Unit) {
            jsInstallStylusViewportGuards()
            jsHideLoader()
        }
        ParlorJigsawApp(viewModel = viewModel)
    }
}

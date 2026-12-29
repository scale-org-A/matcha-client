import { useRef, useState, useEffect } from 'react';
import { useGSAP } from '@gsap/react';
import { gsap, prefersReducedMotion } from '../../lib/gsap';
import './InstallStage.css';

/**
 * The install beat: the actual installer, rebuilt in the browser and driven by scroll.
 *
 * Not a screenshot. The markup and styling are ported from matcha-installer/src (index.html and
 * styles.css), so it is crisp at any size and every part of it can animate -- the channel select
 * settles, the path fills in, the OptiFine box ticks, the install button fills with its glowing
 * green progress, the panel fades out, and the launch button takes its place. Scrolling runs the
 * install the same way clicking would.
 */

const STEPS = ['Choose your settings.', 'Click install.', "Open Minecraft."];

export default function InstallStage() {
	const root = useRef<HTMLDivElement>(null);
	const labelRef = useRef<HTMLSpanElement>(null);
	const [reduced, setReduced] = useState(false);

	useEffect(() => {
		setReduced(prefersReducedMotion());
	}, []);

	useGSAP(
		() => {
			if (!root.current || reduced) return;

			const stage = root.current;
			// `stage` (.install) is the tall scroll runway; .install-pin is the 100svh viewport that
			// should visually stay put. Pinning `stage` itself doubles the spacer height.
			const pinTarget = stage.querySelector<HTMLElement>('.install-pin');
			const set = gsap.quickSetter(stage, 'css') as unknown as (vars: Record<string, string>) => void;
			const label = labelRef.current;

			const v = {
				windowIn: 0,
				channel: 0,
				path: 0,
				tick: 0,
				fill: 0,
				panelOut: 0,
				done: 0,
				launch: 0,
			};

			const tl = gsap.timeline({
				scrollTrigger: {
					trigger: stage,
					start: 'top top',
					end: '+=2400',
					scrub: 0.5,
					pin: pinTarget,
					pinSpacing: true,
					anticipatePin: 1,
				},
			});

			// The window itself arrives first, so there is something on screen immediately.
			tl.to(v, { windowIn: 1, duration: 0.08, ease: 'none' }, 0);

			// Step one: the options get set. Each lands in turn rather than all at once.
			tl.to(v, { channel: 1, duration: 0.06, ease: 'none' }, 0.08);
			tl.to(v, { path: 1, duration: 0.06, ease: 'none' }, 0.14);
			tl.to(v, { tick: 1, duration: 0.06, ease: 'none' }, 0.2);

			// Step two: the install runs. The fill is the installer's own glowing green bar. The panel
			// clears once the install is under way, exactly as it does in the app.
			tl.to(v, { fill: 1, duration: 0.24, ease: 'none' }, 0.28);
			tl.to(v, { panelOut: 1, duration: 0.08, ease: 'none' }, 0.52);

			// Step three: success, and the launch button swaps in.
			tl.to(v, { done: 1, duration: 0.08, ease: 'none' }, 0.62);
			tl.to(v, { launch: 1, duration: 0.08, ease: 'none' }, 0.7);

			tl.eventCallback('onUpdate', () => {
				set({
					'--window-in': String(v.windowIn),
					'--channel': String(v.channel),
					'--path': String(v.path),
					'--tick': String(v.tick),
					'--fill': String(v.fill),
					'--panel-out': String(v.panelOut),
					'--done': String(v.done),
					'--launch': String(v.launch),
				});

				// The button's own label tracks the run, the way the real one does.
				if (label) {
					const percent = Math.round(v.fill * 100);

					label.textContent =
						v.fill <= 0 ? 'Install' : v.fill < 1 ? `Installing… ${percent}%` : 'Installed';
				}
			});

			// Steps arrive with their beat but stay put afterwards: a list that erased itself as you
			// read it would be worse than useless, so unlike the other sections' captions these only
			// ever fade in, never out.
			STEPS.forEach((_, index) => {
				const start = index / STEPS.length;

				tl.fromTo(
					`[data-step="${index + 1}"]`,
					{ opacity: 0, y: 24 },
					{ opacity: 1, y: 0, duration: 0.15, ease: 'none' },
					start,
				);
			});

			return () => {
				tl.scrollTrigger?.kill();
			};
		},
		{ scope: root, dependencies: [reduced] },
	);

	return (
		<section className={`install ${reduced ? 'is-reduced' : ''}`} ref={root}>
			<div className="install-pin">
				<div className="shell install-inner">
					<div className="install-copy">
						<h2 className="install-title">Install Matcha in a minute.</h2>

						<ol className="steps">
							{STEPS.map((step, index) => (
								<li className="step" data-step={index + 1} key={step}>
									<span className="step-num">{index + 1}</span>
									<span className="step-text">{step}</span>
								</li>
							))}
						</ol>

						<p className="install-note">Available for Windows, macOS and Linux.</p>
					</div>

					{/* The installer window, ported from matcha-installer/src. */}
					<div className="installer" aria-hidden="true">
						<header className="titlebar">
							<div className="titlebar-brand">
								<span className="titlebar-mark">🍵</span>
								<span>Matcha Client Installer</span>
							</div>
							<div className="titlebar-controls">
								<span className="titlebar-button">&#8211;</span>
								<span className="titlebar-button close">&#10005;</span>
							</div>
						</header>

						<main className="content">
							<div className="logo-lockup">
								<div className="logo-mark">🍵</div>
								<h1>MATCHA CLIENT</h1>
								<p className="success-subtitle">You're all set.</p>
							</div>

							<div className="info-panel">
								<div className="detail-row">
									<span className="detail-label">Release channel</span>
									<span className="channel-select">Release</span>
								</div>

								<div className="detail-row">
									<span className="detail-label">Install location</span>
									<div className="path-control">
										<span className="detail-value path">.minecraft</span>
										<span className="change-path-button">Change</span>
									</div>
								</div>

								<div className="option-row">
									<span className="option-box" />
									<span className="option-label">Install OptiFine</span>
								</div>
							</div>
						</main>

						<footer className="bottom-bar">
							<div className="install-button">
								<span className="install-button-fill" />
								<span className="install-button-label" ref={labelRef}>
									Install
								</span>
							</div>
							<div className="launch-button">Launch Minecraft</div>
						</footer>
					</div>
				</div>
			</div>
		</section>
	);
}

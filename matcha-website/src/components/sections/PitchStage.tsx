import { useRef, useState, useEffect } from 'react';
import { useGSAP } from '@gsap/react';
import { gsap, prefersReducedMotion } from '../../lib/gsap';
import { SITE_BASE } from '../../consts';
import './PitchStage.css';

/**
 * The middle of the presentation: one game screen, four things happening to it.
 *
 * Rebuilt as absolutely-positioned HTML rather than an SVG viewBox: every coordinate below is a
 * percentage of the 1024x576 reference space the original design used, so the scene reflows with
 * its container's real aspect ratio instead of being stretched by preserveAspectRatio="slice". HTML
 * text also stays crisp at any zoom, where the SVG version rasterized at the browser's whim.
 *
 *   1. The mods appear on the screen one at a time, each in the corner it really lives in.
 *   2. A cursor picks the keystrokes block up, carries it across with guides snapping, and drops
 *      it in another corner.
 *   3. Its settings panel opens and the sliders move -- and the block changes as they do.
 *   4. Everything settles and the frame counter runs up, for the closing line.
 */

const REF_W = 1024;
const REF_H = 576;
const pct = (v: number, total: number) => `${(v / total) * 100}%`;

// The HUD elements, in the corners the client's defaults put them, in the order they arrive.
const ELEMENTS = [
	{ id: 'fps', label: null, x: 64, y: 58, w: 100, h: 36, order: 1 },
	{ id: 'ping', label: '18ms', x: 64, y: 104, w: 100, h: 36, order: 2 },
	{ id: 'cps', label: '6 CPS', x: 64, y: 150, w: 110, h: 36, order: 3 },
	{ id: 'coords', label: '-118, 64, 240', x: 64, y: 196, w: 178, h: 36, order: 4 },
	{ id: 'server', label: 'hypixel.net', x: 64, y: 242, w: 156, h: 36, order: 5 },
];

// Drag endpoints for the keystrokes block, shared by the block, the guides and the cursor so the
// three cannot drift apart.
const DRAG = { fromX: 76, fromY: 396, toX: 792, toY: 376 };

const BEATS = [
	{
		title: 'Brewed with your favorite mods.',
		sub: "Frames, ping, clicks, coordinates, armour, potions. The ones you'd actually switch on.",
	},
	{
		title: 'Garnish it to make it yours.',
		sub: "Pick mods up, drop them where you want. Snap to the edges or what's already there.",
	},
	{
		title: 'Whatever is your cup of tea.',
		sub: 'Size, spacing, what each one shows. Every mod opens up, and every change happens while you watch.',
	},
	{
		title: "Call Matcha performative.",
		sub: "It's not an insult to us. We're performative like that.",
	},
];

// The FPS mod ticks in real time rather than showing a fixed number, and it hovers high --
// the client's whole pitch is speed, so the one live number on screen should read as fast.
const FPS_BASE = 540;
const FPS_JITTER = 24;

export default function PitchStage({ posterSrc }: { posterSrc: string }) {
	const root = useRef<HTMLDivElement>(null);
	const [reduced, setReduced] = useState(false);
	const [fps, setFps] = useState(FPS_BASE);

	useEffect(() => {
		setReduced(prefersReducedMotion());
	}, []);

	useEffect(() => {
		const id = setInterval(() => {
			setFps(FPS_BASE + Math.round((Math.random() - 0.5) * 2 * FPS_JITTER));
		}, 1000);
		return () => clearInterval(id);
	}, []);

	useGSAP(
		() => {
			if (!root.current || reduced) return;

			const stage = root.current;
			// `stage` (.pitch) is the tall scroll runway; .pitch-pin is the 100svh viewport that
			// should visually stay put. Pinning `stage` itself doubles the spacer height.
			const pinTarget = stage.querySelector<HTMLElement>('.pitch-pin');
			const set = gsap.quickSetter(stage, 'css') as unknown as (vars: Record<string, string>) => void;

			const v = {
				screenIn: 0,
				modsIn: 0,
				cursorIn: 0,
				grab: 0,
				travel: 0,
				panelIn: 0,
				vSize: 0,
				vGap: 0,
				fpsScale: 1,
			};

			const tl = gsap.timeline({
				scrollTrigger: {
					trigger: stage,
					start: 'top top',
					end: '+=5600',
					scrub: 0.5,
					pin: pinTarget,
					pinSpacing: true,
					anticipatePin: 1,
				},
			});

			// 1. The screen, then the mods arriving one after another.
			tl.to(v, { screenIn: 1, duration: 0.04, ease: 'none' }, 0);
			tl.to(v, { modsIn: 1, duration: 0.136, ease: 'none' }, 0.024);

			// 2. The drag: reach in, grab, carry, let go.
			tl.to(v, { cursorIn: 1, duration: 0.04, ease: 'none' }, 0.2);
			tl.to(v, { grab: 1, duration: 0.032, ease: 'none' }, 0.24);
			tl.to(v, { travel: 1, duration: 0.096, ease: 'none' }, 0.272);
			tl.to(v, { grab: 0, duration: 0.032, ease: 'none' }, 0.368);
			tl.to(v, { cursorIn: 0, duration: 0.048, ease: 'none' }, 0.416);

			// 3. The panel, then each control moving in turn.
			tl.to(v, { panelIn: 1, duration: 0.056, ease: 'none' }, 0.448);
			tl.to(v, { vSize: 1, duration: 0.056, ease: 'none' }, 0.512);
			tl.to(v, { vGap: 1, duration: 0.056, ease: 'none' }, 0.552);
			tl.to(v, { panelIn: 0, duration: 0.048, ease: 'none' }, 0.656);

			// 4. The FPS mod, having proven itself, grows to make the point unmissable. Finishes well
			// before the pin releases, so it has settled before Capes scrolls up over it.
			tl.to(v, { fpsScale: 4, duration: 0.1, ease: 'none' }, 0.72);

			tl.eventCallback('onUpdate', () => {
				set({
					'--screen-in': String(v.screenIn),
					'--mods-in': String(v.modsIn),
					'--cursor-in': String(Math.max(0, v.cursorIn)),
					'--grab': String(v.grab),
					'--travel': String(v.travel),
					'--panel-in': String(Math.max(0, v.panelIn)),
					'--v-size': String(v.vSize),
					'--v-gap': String(v.vGap),
					'--fps-scale': String(v.fpsScale),
				});
			});

			BEATS.forEach((_, index) => {
				const start = index / BEATS.length;
				const end = (index + 1) / BEATS.length;
				const selector = `[data-pitch-beat="${index + 1}"]`;

				tl.fromTo(
					selector,
					{ opacity: 0, y: 24 },
					{ opacity: 1, y: 0, duration: (end - start) * 0.4, ease: 'none' },
					start,
				);

				if (index < BEATS.length) {
					tl.to(selector, { opacity: 0, y: -24, duration: (end - start) * 0.4, ease: 'none' }, end - (end - start) * 0.4);
				}
			});

			return () => {
				tl.scrollTrigger?.kill();
			};
		},
		{ scope: root, dependencies: [reduced] },
	);

	return (
		<section className={`pitch ${reduced ? 'is-reduced' : ''}`} ref={root}>
			<div className="pitch-pin">
				<div
					className="stage-art"
					aria-hidden="true"
					style={
						{
							'--from-x': pct(DRAG.fromX, REF_W),
							'--from-y': pct(DRAG.fromY, REF_H),
							'--to-x': pct(DRAG.toX, REF_W),
							'--to-y': pct(DRAG.toY, REF_H),
							// Unitless counterparts of the above, for the one place (the keys block's
							// drag transform) that needs to multiply by container query units instead
							// of using a bare percentage -- see the comment on .keys in PitchStage.css.
							'--from-x-cqw': (DRAG.fromX / REF_W) * 100,
							'--from-y-cqh': (DRAG.fromY / REF_H) * 100,
							'--to-x-cqw': (DRAG.toX / REF_W) * 100,
							'--to-y-cqh': (DRAG.toY / REF_H) * 100,
						} as React.CSSProperties
					}
				>
					<div className="scene">
						<div className="screen">
							<video
								className="screen-video"
								autoPlay
								loop
								muted
								playsInline
								disablePictureInPicture
								preload="auto"
								poster={posterSrc}
								aria-label="Matcha Client's HUD editor, dragging and resizing a mod"
							>
								<source src={`${SITE_BASE}pitch-loop.webm`} type="video/webm" />
							</video>

							<div className="hud-stack">
								{ELEMENTS.map((element) => (
									<div
										key={element.id}
										className={`hud-el ${element.id === 'fps' ? 'hud-el-fps' : ''}`}
										style={{
											'--slot': element.order / 8,
											'--hud-h': `${(element.h / REF_H) * 100}cqh`,
										} as React.CSSProperties}
									>
										{element.id === 'fps' ? `${fps} FPS` : element.label}
									</div>
								))}
							</div>
						</div>
						<div className="guide guide-h" />

						{/* The keystrokes block: dragged, then configured. */}
						<div className="keys">
							<div className="key-plate" />
							<div className="key-rows">
								<div className="key key-w" />
								<div className="key key-a" />
								<div className="key key-s" />
								<div className="key key-d" />
								<div className="key key-space" />
							</div>
							{/* Appears when the Show CPS toggle is switched on. */}
							<span className="key-cps">6 CPS</span>
						</div>

						{/* The cursor doing the dragging. */}
						<svg className="cursor" width="22" height="31" viewBox="0 0 22 31" aria-hidden="true">
							<path
								d="M0 0 L0 28 L7.7 20.3 L13 30.5 L17.9 28.4 L12.6 18.6 L21.4 18.6 Z"
								fill="currentColor"
								stroke="#0b0e0b"
								strokeWidth="2"
								strokeLinejoin="round"
							/>
						</svg>

						{/* The settings panel, opening beside the block once it has landed. */}
						<div className="panel">
							<p className="panel-title">Keystrokes</p>

							<div className="setting">
								<span className="setting-label">Key size</span>
								<div className="track">
									<div className="track-fill" />
									<div className="knob" />
								</div>
							</div>

							<div className="setting is-gap">
								<span className="setting-label">Gap</span>
								<div className="track">
									<div className="track-fill" />
									<div className="knob" />
								</div>
							</div>
						</div>

						{/* The counter for the closing line removed */}
					</div>
				</div>

				<div className="shell pitch-copy">
					{BEATS.map((beat, index) => (
						<div className="pitch-line" data-pitch-beat={index + 1} key={beat.title}>
							<h2 className="beat-title">{beat.title}</h2>
							<p className="beat-sub">{beat.sub}</p>
						</div>
					))}
				</div>
			</div>
		</section>
	);
}

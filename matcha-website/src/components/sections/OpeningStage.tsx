import { useRef, useState, useEffect } from 'react';
import { useGSAP } from '@gsap/react';
import { gsap, prefersReducedMotion } from '../../lib/gsap';
import Logo from '../Logo';
import { REPO_RELEASES, SITE_BASE, SITE_TAGLINE, SITE_DESCRIPTION } from '../../consts';
import './OpeningStage.css';

interface Props {
	highlightedCode: string;
	posterSrc: string;
}

/**
 * The opening: hero and x-ray reveal as one continuous pinned shot, driven by a single
 * ScrollTrigger with scrub instead of the hand-rolled progress math the previous version used.
 *
 *   0.00 - 0.16  hero copy holds; the frame sits in the lower third, angled and cropped
 *   0.06 - 0.26  the frame rises and flattens to fill the screen
 *   0.42 - 0.66  the screenshot wipes downward, revealing the code beneath it
 *   0.46 - 1.00  the code keeps scrolling past, accelerating as it goes
 *
 * "Not your normal cup of tea" holds through the middle third, "You can see inside this one"
 * through the last third -- the same two-caption beat split the original had, just expressed as
 * ScrollTrigger labels on the same timeline rather than a separate class-toggling pass.
 */
export default function OpeningStage({ highlightedCode, posterSrc }: Props) {
	const root = useRef<HTMLDivElement>(null);
	const codeRef = useRef<HTMLDivElement>(null);
	const [reduced, setReduced] = useState(false);

	useEffect(() => {
		setReduced(prefersReducedMotion());
	}, []);

	useGSAP(
		() => {
			if (!root.current || reduced) return;

			const stage = root.current;
			// `stage` (.opening) is the tall scroll runway; its direct child .opening-pin is the
			// 100svh viewport that should visually stay put. Pinning `stage` itself (the default
			// target when `pin: true` is given with no element) pins the whole 6200px-tall runway,
			// which is what was compounding the spacer height into roughly double what it should be.
			const pinTarget = stage.querySelector<HTMLElement>('.opening-pin');
			const set = gsap.quickSetter(stage, 'css') as unknown as (vars: Record<string, string>) => void;
			const codeEl = codeRef.current?.querySelector('pre');

			const state = { heroOut: 0, rise: 0, wipe: 0, codeScroll: 0 };

			const tl = gsap.timeline({
				scrollTrigger: {
					trigger: stage,
					start: 'top top',
					end: '+=6200',
					scrub: 0.5,
					pin: pinTarget,
					pinSpacing: true,
					anticipatePin: 1,
				},
			});

			// Hero copy leaves early, before the frame starts moving in earnest.
			tl.to(state, { heroOut: 1, duration: 0.1, ease: 'none' }, 0.05);
			// The frame rises from the lower third to full bleed, losing its angle and inset as it goes.
			tl.to(state, { rise: 1, duration: 0.3, ease: 'none' }, 0.05);
			// The wipe starts well after the rise finishes -- the full screenshot holds the screen alone
			// while the suspense caption sits on it.
			tl.to(state, { wipe: 1, duration: 0.3, ease: 'none' }, 0.5);
			// Once the cut is open the file keeps travelling, accelerating as it goes (cubic-out).
			tl.to(
				state,
				{
					codeScroll: 1,
					duration: 0.54,
					ease: 'power3.in',
				},
				0.46,
			);

			tl.eventCallback('onUpdate', () => {
				const overflow = codeEl ? Math.max(0, codeEl.scrollHeight - window.innerHeight) : 0;

				set({
					'--hero-out': String(state.heroOut),
					'--rise': String(state.rise),
					'--wipe': String(state.wipe),
					'--code-scroll': String(state.codeScroll * overflow),
				});
			});

			// Two caption beats, matching the pitch section's pattern: each line fades in, holds,
			// then fades out as the next one takes over.
			const captionTl = gsap.timeline({
				scrollTrigger: {
					trigger: stage,
					start: 'top top',
					end: '+=6200',
					scrub: 0.5,
				},
			});

			captionTl.fromTo(
				'[data-caption="1"]',
				{ opacity: 0, y: 24 },
				{ opacity: 1, y: 0, duration: 0.2, ease: 'none' },
				0.2,
			);

			captionTl.to(
				'[data-caption="1"]',
				{ opacity: 0, y: -24, duration: 0.1, ease: 'none' },
				0.5,
			);

			captionTl.fromTo(
				'[data-caption="2"]',
				{ opacity: 0, y: 24 },
				{ opacity: 1, y: 0, duration: 0.2, ease: 'none' },
				0.6,
			);

			captionTl.to(
				'[data-caption="2"]',
				{ opacity: 0, y: -24, duration: 0.1, ease: 'none' },
				0.9,
			);

			return () => {
				tl.scrollTrigger?.kill();
				captionTl.scrollTrigger?.kill();
			};
		},
		{ scope: root, dependencies: [reduced] },
	);

	return (
		<section className={`opening ${reduced ? 'is-reduced' : ''}`} ref={root}>
			<div className="opening-pin">
				{/* Hero copy. Fades and lifts as the frame takes over. */}
				<div className="shell hero-copy">
					<h1 className="hero-title">{SITE_TAGLINE}</h1>

					<p className="hero-sub">{SITE_DESCRIPTION}</p>

					<div className="hero-actions">
						<a href={REPO_RELEASES} className="btn btn-primary">
							Download
						</a>
					</div>
				</div>

				{/* The frame. Starts low and angled, rises to fill the screen, then gets cut open. */}
				<div className="frame">
					<div className="frame-inner">
						{/* Layer 1: the code, always underneath. */}
						<div
							className="frame-code"
							ref={codeRef}
							dangerouslySetInnerHTML={{ __html: highlightedCode }}
						/>

						{/* Layer 2: the looping main-menu background, clipped away downwards. */}
						<div className="frame-shot">
							<video
								autoPlay
								loop
								muted
								playsInline
								disablePictureInPicture
								preload="auto"
								poster={posterSrc}
								aria-label="Matcha Client's main menu, over a blurred in-game panorama"
							>
								<source src={`${SITE_BASE}loop.webm`} type="video/webm" />
							</video>
						</div>

						<div className="frame-seam" aria-hidden="true" />
					</div>
				</div>

				{/* Captions over the frame. */}
				<div className="shell reveal-copy">
					<div className="reveal-line" data-caption="1">
						<h2 className="reveal-title">Not your normal cup of tea.</h2>
						<p className="reveal-sub">
							Matcha Client is fundamentally different from other Minecraft clients.
						</p>
					</div>
					<div className="reveal-line" data-caption="2">
						<h2 className="reveal-title">This one is see-through.</h2>
						<p className="reveal-sub">
							Every line of code is open source, meaning you can add your own features, cosmetics, and more.
						</p>
					</div>
				</div>
			</div>
		</section>
	);
}

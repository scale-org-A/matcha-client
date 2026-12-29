import { useRef, useState, useEffect } from 'react';
import { useGSAP } from '@gsap/react';
import { gsap, ScrollTrigger, prefersReducedMotion } from '../../lib/gsap';
import './CapesStage.css';

interface Cape {
	id: string;
	name: string;
	src: string;
}

interface Props {
	capes: Cape[];
	contributingHref: string;
}

/**
 * The cosmetics beat: a row of capes that scrolls sideways for as long as you keep scrolling.
 *
 * The row is rendered three times over. Drift is taken modulo one copy's width, so when the first
 * copy has moved fully out of frame the transform wraps back and the next copy is already exactly
 * where it left off -- the row never runs out and never visibly jumps.
 */
export default function CapesStage({ capes, contributingHref }: Props) {
	const root = useRef<HTMLDivElement>(null);
	const beltRef = useRef<HTMLDivElement>(null);
	const [reduced, setReduced] = useState(false);

	useEffect(() => {
		setReduced(prefersReducedMotion());
	}, []);

	useGSAP(
		() => {
			if (!root.current || !beltRef.current || reduced) return;

			const stage = root.current;
			const belt = beltRef.current;
			// `stage` (.capes) is the tall scroll runway; .capes-pin is the 100svh viewport that
			// should visually stay put. Pinning `stage` itself doubles the spacer height.
			const pinTarget = stage.querySelector<HTMLElement>('.capes-pin');

			let beltWidth = belt.getBoundingClientRect().width / 3;

			const onResize = () => {
				beltWidth = belt.getBoundingClientRect().width / 3;
			};

			const resizeObserver = new ResizeObserver(onResize);
			resizeObserver.observe(belt);

			const set = gsap.quickSetter(stage, 'css') as unknown as (vars: Record<string, string>) => void;
			const v = { progress: 0 };

			const trigger = ScrollTrigger.create({
				trigger: stage,
				start: 'top top',
				end: '+=3000',
				scrub: 0.5,
				pin: pinTarget,
				pinSpacing: true,
				anticipatePin: 1,
				onUpdate: (self) => {
					v.progress = self.progress;

					// Eased travel across the whole runway, always net-forward, so the belt reads as
					// one continuous drift rather than a bounce.
					const eased = (-(Math.cos(Math.PI * v.progress) - 1) / 2) * (beltWidth / 2);
					const drift = beltWidth > 0 ? -eased : 0;

					set({ '--drift': `${drift.toFixed(2)}px` });
				},
			});

			const captionTl = gsap.timeline({
				scrollTrigger: {
					trigger: stage,
					start: 'top top',
					end: '+=3000',
					scrub: 0.5,
				},
			});

			captionTl.fromTo(
				'[data-capes-beat="1"]',
				{ opacity: 0, y: 24 },
				{ opacity: 1, y: 0, duration: 0.2, ease: 'none' },
				0,
			);
			captionTl.to('[data-capes-beat="1"]', { opacity: 0, y: -24, duration: 0.2, ease: 'none' }, 0.4);
			captionTl.fromTo(
				'[data-capes-beat="2"]',
				{ opacity: 0, y: 24 },
				{ opacity: 1, y: 0, duration: 0.2, ease: 'none' },
				0.5,
			);
			captionTl.to('[data-capes-beat="2"]', { opacity: 0, y: -24, duration: 0.2, ease: 'none' }, 0.9);

			return () => {
				trigger.kill();
				captionTl.scrollTrigger?.kill();
				resizeObserver.disconnect();
			};
		},
		{ scope: root, dependencies: [reduced] },
	);

	const row = (copy: number) => (
		<ul className="capes-row" key={copy} data-copy={copy}>
			{capes.map((cape) => (
				<li className="cape" key={`${copy}-${cape.id}`}>
					<div className="cape-art">
						<img src={cape.src} alt={`${cape.name} cape`} className="cape-flat" loading="lazy" />
					</div>
					<p className="cape-name">{cape.name}</p>
				</li>
			))}
		</ul>
	);

	return (
		<section className={`capes ${reduced ? 'is-reduced' : ''}`} ref={root}>
			<div className="capes-pin">
				<div className="shell capes-copy">
					<div className="capes-line" data-capes-beat="1">
						<h2 className="beat-title">
							All cosmetics.
							<br />
							On the house.
						</h2>
						<p className="beat-sub">
							No store, no tiers, nothing to unlock. Somebody made these for fun and now they're
							yours.
						</p>
					</div>

					<div className="capes-line" data-capes-beat="2">
						<h2 className="beat-title">
							Made one?
							<br />
							Send it over.
						</h2>
						<p className="beat-sub">
							Draw something good and it goes in the client with your name next to it.{' '}
							<a href={contributingHref} className="capes-link">
								Add a cosmetic &rarr;
							</a>
						</p>
					</div>
				</div>

				{/* The looping belt. */}
				<div className="capes-track">
					<div className="capes-belt" ref={beltRef}>
						{row(1)}
						{row(2)}
						{row(3)}
					</div>
				</div>
			</div>
		</section>
	);
}

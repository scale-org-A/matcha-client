import { useId } from 'react';

/**
 * The Matcha mark, ported from matchaclient.client.ui.screen.MatchaMark.
 *
 * The Java version draws the badge from primitives with every dimension expressed as a fraction
 * of the requested size; those same fractions are reproduced here on a 100x100 viewBox, so this
 * is the same mark rather than a redrawing of it:
 *
 *   - badge corner radius   size * 0.28
 *   - leaf                  0.52 tall, 0.30 wide, centred at 0.46
 *   - leaf silhouette       sin(pi * t) ^ 0.72   (fitted to one cubic per side)
 *   - midrib                t in [0.08, 0.92]
 *   - stem                  starts at 0.62, runs 0.14
 *   - badge gradient        MATCHA_DEEP brightened 6% into #0F1A0B, at 115 degrees
 *   - rim                   MATCHA_BRIGHT at 35% alpha
 */
interface Props {
	/** Rendered size in pixels; the mark is square. */
	size?: number;
	className?: string;
	/** Adds the slow idle sheen the client draws. Off for small sizes and in-text uses. */
	animated?: boolean;
}

export default function Logo({ size = 40, className = '', animated = false }: Props) {
	// Unique per instance so multiple marks on one page cannot collide on gradient ids.
	const uid = useId().replace(/[^a-zA-Z0-9]/g, '');

	return (
		<svg
			width={size}
			height={size}
			viewBox="0 0 100 100"
			fill="none"
			xmlns="http://www.w3.org/2000/svg"
			className={`matcha-mark ${animated ? 'is-animated' : ''} ${className}`}
			role="img"
			aria-label="Matcha Client"
		>
			<defs>
				{/* 115 degrees in Gradient.of terms, top-left to bottom-right. */}
				<linearGradient id={`badge-${uid}`} x1="0" y1="0" x2="0.42" y2="1">
					<stop offset="0" stopColor="#3a7522" />
					<stop offset="1" stopColor="#0f1a0b" />
				</linearGradient>

				<linearGradient id={`leaf-${uid}`} x1="0.2" y1="0" x2="0.8" y2="1">
					<stop offset="0" stopColor="#9ccc65" />
					<stop offset="1" stopColor="#7cb342" />
				</linearGradient>

				<linearGradient id={`sheen-${uid}`} x1="0" y1="0" x2="0.15" y2="1">
					<stop offset="0" stopColor="#ffffff" stopOpacity="0.1" />
					<stop offset="1" stopColor="#ffffff" stopOpacity="0" />
				</linearGradient>
			</defs>

			<rect width="100" height="100" rx="28" fill={`url(#badge-${uid})`} />

			{/* The stem sits under the leaf, as in the Java draw order. */}
			<path
				d="M50,62 L50,76"
				stroke="#3a7522"
				strokeOpacity="0.8"
				strokeWidth="2.2"
				strokeLinecap="round"
			/>

			<path
				d="M50,20C69.66,32.01 69.66,59.99 50,72C30.34,59.99 30.34,32.01 50,20Z"
				fill={`url(#leaf-${uid})`}
			/>

			<path
				d="M50,24.2 L50,67.8"
				stroke="#33691e"
				strokeOpacity="0.55"
				strokeWidth="1.4"
				strokeLinecap="round"
			/>

			<rect className="mark-sheen" width="100" height="45" rx="28" fill={`url(#sheen-${uid})`} />

			<rect
				x="0.6"
				y="0.6"
				width="98.8"
				height="98.8"
				rx="27.6"
				stroke="#9ccc65"
				strokeOpacity="0.35"
				strokeWidth="1.2"
			/>
		</svg>
	);
}

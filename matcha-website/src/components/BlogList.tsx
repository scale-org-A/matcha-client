import { useRef } from 'react';
import { useReveal } from '../hooks/useReveal';
import './BlogList.css';

interface Post {
	id: string;
	title: string;
	description: string;
	pubDate: string;
	version?: string;
	heroImageSrc?: string;
}

interface Props {
	latest: Post;
	rest: Post[];
}

const formatDate = (iso: string) =>
	new Date(iso).toLocaleDateString('en-us', { year: 'numeric', month: 'short', day: 'numeric' });

/**
 * The blog list's client-side half: everything here needs `useReveal`'s scroll-triggered
 * one-time fade-in, which needs a live DOM to observe, so this can't be plain Astro markup.
 */
export default function BlogList({ latest, rest }: Props) {
	const root = useRef<HTMLDivElement>(null);

	useReveal(root, '.lead-card, .post-row-item');

	return (
		<div ref={root}>
			<a href={`/blog/${latest.id}/`} className="lead-card">
				{latest.heroImageSrc && (
					<div className="lead-art">
						<img src={latest.heroImageSrc} alt="" />
					</div>
				)}

				<div className="lead-body">
					<p className="post-meta">
						{latest.version && <span className="post-version">v{latest.version}</span>}
						<time dateTime={latest.pubDate}>{formatDate(latest.pubDate)}</time>
					</p>
					<h2 className="lead-title">{latest.title}</h2>
					<p className="lead-desc">{latest.description}</p>
					<span className="lead-go">Read it &rarr;</span>
				</div>
			</a>

			{rest.length > 0 && (
				<ul className="post-list">
					{rest.map((post) => (
						<li className="post-row-item" key={post.id}>
							<a href={`/blog/${post.id}/`} className="post-row">
								<p className="post-meta">
									{post.version && <span className="post-version">v{post.version}</span>}
									<time dateTime={post.pubDate}>{formatDate(post.pubDate)}</time>
								</p>
								<h2 className="post-title">{post.title}</h2>
								<p className="post-desc">{post.description}</p>
							</a>
						</li>
					))}
				</ul>
			)}
		</div>
	);
}

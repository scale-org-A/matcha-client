import { getCollection } from 'astro:content';
import rss from '@astrojs/rss';
import { SITE_BASE, SITE_DESCRIPTION, SITE_TITLE } from '../consts';

export async function GET(context) {
	// Newest first: readers and aggregators both expect reverse chronological order, and
	// getCollection returns entries in whatever order the loader happened to find them.
	const posts = (await getCollection('blog')).sort(
		(a, b) => b.data.pubDate.valueOf() - a.data.pubDate.valueOf(),
	);

	return rss({
		title: SITE_TITLE,
		description: SITE_DESCRIPTION,
		site: context.site,
		// Listed explicitly rather than spreading post.data, which would leak the image objects
		// and internal fields into the feed.
		items: posts.map((post) => ({
			title: post.data.title,
			description: post.data.description,
			pubDate: post.data.pubDate,
			link: new URL(`${SITE_BASE}blog/${post.id}/`, context.site).toString(),
		})),
	});
}

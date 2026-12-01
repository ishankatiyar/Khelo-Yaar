import Link from "next/link";

export default function SourcesPage() {
  return <main className="bb-main bb-sources"><p className="bb-eyebrow">ROOTED IN TRADITION</p><h1>TEXTS & ATTRIBUTIONS</h1><p>Our development collection contains 60 line-completion questions from the following pre-modern compositions. Wording follows the linked editions, and other recitation variants may exist. Modern bhajan lyrics and recordings are not included.</p><ul>{[
    ["Rama Raksha Stotra", "Traditionally attributed to Budha Kaushika", "रामरक्षास्तोत्रम्", "403980"],
    ["Achyutashtakam", "Traditionally attributed to Adi Shankara", "अच्युताष्टकम्", "369168"],
    ["Shiva Panchakshara Stotra", "Traditionally attributed to Adi Shankara; 1910 edition", "शिवपञ्चाक्षरस्तोत्रम्", "289329"],
    ["Madhurashtakam", "Vallabhacharya (1479–1531)", "मधुराष्टकम्", "415340"],
  ].map(([title, author, slug, revision]) => <li key={title}><h2>{title}</h2><p>{author}</p><a href={`https://sa.wikisource.org/w/index.php?title=${encodeURIComponent(slug)}&oldid=${revision}`} target="_blank" rel="noreferrer">Source edition & Wikisource contributors ↗</a></li>)}</ul><p>The underlying works are public domain. Our adapted transcription dataset is shared under <a href="https://creativecommons.org/licenses/by-sa/4.0/" target="_blank" rel="noreferrer">CC BY-SA 4.0</a>, with attribution to the authors and Wikisource contributors. Adaptations include selected fragments, quiz blanks, alternative answer groups, and editorial difficulty labels.</p><Link className="button outline" href="/games/bhajan-battle">BACK TO BHAJAN BATTLE</Link></main>;
}

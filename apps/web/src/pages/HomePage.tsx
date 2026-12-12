import { ArrowDownRight, ArrowRight, Activity, Database, GitBranch, ShieldCheck, Waypoints, Waves } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";

const features = [
  { icon: Waypoints, index: "01", title: "Topology context", text: "Compare the declared network with observed devices and reason about the services that depend on a path." },
  { icon: Activity, index: "02", title: "Evidence in context", text: "Bring normalized events, probes and measurements together with their source and collection time." },
  { icon: GitBranch, index: "03", title: "Explain the diagnosis", text: "Review ranked fault candidates alongside the signals and rules that support or contradict them." },
  { icon: ShieldCheck, index: "04", title: "Verify recovery", text: "Keep an operational action bounded and require a separate observation to confirm the result." },
];

const scenarios = ["Link failure", "Packet loss", "High latency", "DNS failure", "Congestion"];

function BrandMark() {
  return (
    <svg aria-hidden="true" className="site-mark" viewBox="0 0 40 40" fill="none">
      <path d="M8 20h7l5-9 7 18 5-9h2" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
      <circle cx="8" cy="20" r="3" fill="currentColor" />
      <circle cx="20" cy="11" r="3" fill="currentColor" />
      <circle cx="27" cy="29" r="3" fill="currentColor" />
      <circle cx="34" cy="20" r="3" fill="currentColor" />
    </svg>
  );
}

function DeclaredTopology() {
  const nodes = [
    ["edge-r1", 73, 102, "router"], ["core-r1", 200, 70, "router"], ["core-r2", 200, 136, "router"],
    ["access-r1", 335, 70, "router"], ["access-r2", 335, 136, "router"],
    ["dns-srv", 474, 44, "host"], ["web-srv", 474, 91, "host"], ["client-1", 474, 139, "host"],
    ["client-2", 474, 186, "host"], ["traffic-gen", 335, 199, "host"],
  ] as const;
  const links = [[73,102,200,70],[73,102,200,136],[200,70,335,70],[200,136,335,136],[200,70,200,136],[335,70,474,44],[335,70,474,91],[335,136,474,139],[335,136,474,186],[335,136,335,199]];
  return (
    <div className="topology-figure">
      <div className="topology-figure-head"><span className="figure-kicker">LAB MAP / DECLARED</span><span className="figure-key"><i /> router <i className="host-key" /> host</span></div>
      <svg viewBox="0 0 540 230" role="img" aria-labelledby="map-title map-desc">
        <title id="map-title">Declared NetSentinel lab topology</title>
        <desc id="map-desc">Five routers and five hosts connected in the lab configuration. This diagram shows declared links, not live reachability.</desc>
        <defs><linearGradient id="trace" x1="0" x2="1"><stop stopColor="#5b88ed" /><stop offset="1" stopColor="#43bdb2" /></linearGradient></defs>
        {links.map(([x1,y1,x2,y2],i) => <line key={i} x1={x1} y1={y1} x2={x2} y2={y2} className="topology-link" />)}
        {nodes.map(([name,x,y,type]) => <g key={name} className={`topology-node ${type}`} transform={`translate(${x} ${y})`}>
          <circle r="8" /><text x="0" y="24" textAnchor="middle">{name}</text>
        </g>)}
      </svg>
      <div className="topology-figure-foot"><span><b>10</b> declared nodes</span><span><b>10</b> declared links</span><span className="figure-state"><span className="state-square" /> Runtime state not asserted</span></div>
    </div>
  );
}

export function HomePage() {
  const [menuOpen, setMenuOpen] = useState(false);
  const menuButton = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (!menuOpen) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") { setMenuOpen(false); menuButton.current?.focus(); }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [menuOpen]);

  const closeMenu = () => setMenuOpen(false);
  return (
    <div className="site-page">
      <a className="skip-link" href="#main-content">Skip to content</a>
      <header className="site-header">
        <div className="site-header-inner">
          <a className="site-brand" href="/" aria-label="NetSentinel AI home"><BrandMark /><span>NetSentinel<span className="brand-ai"> AI</span></span></a>
          <button ref={menuButton} className="site-menu-toggle" type="button" aria-label={menuOpen ? "Close menu" : "Open menu"} aria-expanded={menuOpen} aria-controls="site-navigation" onClick={() => setMenuOpen(v => !v)}><span /><span /></button>
          <nav id="site-navigation" className={`site-nav ${menuOpen ? "is-open" : ""}`} aria-label="Main navigation">
            <a href="#product" onClick={closeMenu}>Product</a><a href="#capabilities" onClick={closeMenu}>Capabilities</a><a href="#architecture" onClick={closeMenu}>Architecture</a><a href="#lab" onClick={closeMenu}>Lab</a><a href="https://github.com/karkalashivareddy/COMPUTER-NETWORK-PROJECT/blob/main/README.md" target="_blank" rel="noreferrer" onClick={closeMenu}>Documentation</a><a href="#limits" onClick={closeMenu}>Limitations</a>
            <Link className="site-signin" to="/login" onClick={closeMenu}>Sign in <ArrowRight size={15} /></Link>
          </nav>
        </div>
      </header>

      <main id="main-content">
        <section className="site-hero" id="product">
          <div className="hero-grid" aria-hidden="true" />
          <div className="site-container hero-layout">
            <div className="hero-copy">
              <div className="eyebrow"><span className="eyebrow-mark" /> NETWORK INTELLIGENCE OBSERVATORY</div>
              <h1>See the network.<br />Understand the fault.<br /><em>Verify the recovery.</em></h1>
              <p className="hero-lede">Connect network events to topology, examine evidence behind a diagnosis, and keep recovery actions within a controlled lab boundary.</p>
              <div className="hero-actions"><Link className="cta-primary" to="/login">Open the console <ArrowRight size={17} /></Link><a className="cta-secondary" href="#architecture">Explore the system <ArrowDownRight size={16} /></a></div>
              <div className="hero-note"><span className="note-rule" /> Built for evidence-led network operations and demonstration</div>
            </div>
          <div className="hero-visual"><DeclaredTopology /><div className="hero-visual-caption"><span>ILLUSTRATIVE DECLARED TOPOLOGY</span><span>NOT A LIVE STATUS VIEW</span></div></div>
          </div>
          <div className="hero-bottom site-container"><span>DETECT <b>·</b> DIAGNOSE <b>·</b> EXPLAIN <b>·</b> RECOVER <b>·</b> VERIFY</span><span>Network observability / applied research</span></div>
        </section>

        <section className="intro-section site-container" id="capabilities">
          <div className="section-label">01 / OPERATIONAL WORKFLOW</div>
          <div className="intro-heading"><h2>Signals gain meaning<br />when the network is in view.</h2><p>NetSentinel AI combines network log analysis with topology context and measured observations. The operator can follow evidence from source to diagnosis and inspect the result of a recovery attempt.</p></div>
          <div className="feature-grid">{features.map(({icon:Icon,index,title,text}) => <article className="feature-card" key={index}><div className="feature-top"><span className="feature-icon"><Icon size={19} /></span><span>{index}</span></div><h3>{title}</h3><p>{text}</p></article>)}</div>
        </section>

        <section className="architecture-section" id="architecture">
          <div className="site-container architecture-inner"><div className="section-label light-label">02 / EVIDENCE PATH</div><div className="architecture-heading"><h2>One traceable path<br />through the system.</h2><p>Each component has a defined responsibility. Operational records remain tied to their source and persisted evidence.</p></div>
            <div className="architecture-flow" aria-label="System flow from collectors to independent verification">
              <div><span className="flow-index">01</span><Activity /><strong>Collect</strong><small>Lab observations</small></div><span className="flow-line" aria-hidden="true" />
              <div><span className="flow-index">02</span><Database /><strong>Persist</strong><small>ClickHouse + Neo4j</small></div><span className="flow-line" aria-hidden="true" />
              <div><span className="flow-index">03</span><Waves /><strong>Diagnose</strong><small>Rules + ML evidence</small></div><span className="flow-line" aria-hidden="true" />
              <div><span className="flow-index">04</span><ShieldCheck /><strong>Verify</strong><small>Independent probe</small></div>
            </div>
            <div className="stack-note"><span>JAVA / SPRING BOOT</span><span>NEO4J</span><span>CLICKHOUSE</span><span>PYTHON / FASTAPI</span><span>REACT / TYPESCRIPT</span></div>
          </div>
        </section>

        <section className="lab-section site-container" id="lab">
          <div className="section-label">03 / ISOLATED NETWORK LAB</div><div className="lab-layout"><div><h2>Experiments stay<br />inside the boundary.</h2><p className="lab-copy">The repository declares a Containerlab network with five FRRouting routers and five Linux hosts. The illustration summarizes that design but is not generated from the lab file and does not represent a running lab or current reachability.</p><div className="lab-status"><span className="status-square" /><span><strong>Runtime availability is environment-dependent</strong><small>Live evidence is shown only after a supported lab run and source attestation.</small></span></div></div>
            <div className="scenario-box"><div className="scenario-heading"><span>SCENARIO CATALOGUE</span><span>DECLARED IN REPOSITORY</span></div><ul>{scenarios.map((s,i)=><li key={s}><span className="scenario-number">0{i+1}</span>{s}<span className="scenario-arrow">↗</span></li>)}</ul><p>Scenario definitions do not imply execution or successful recovery.</p></div></div>
        </section>

        <section className="limits-section" id="limits"><div className="site-container limits-layout"><div className="section-label">04 / SCOPE & LIMITATIONS</div><div><h2>Evidence first.<br />Claims kept in scope.</h2><p>NetSentinel AI is an evolving research and engineering project. The public page describes its intended workflow and repository-defined lab; it does not claim a production deployment, certification, customer use, or live network state.</p><a className="text-link" href="https://github.com/karkalashivareddy/COMPUTER-NETWORK-PROJECT" target="_blank" rel="noreferrer">Review the project repository <ArrowRight size={15} /></a></div></div></section>
      </main>

      <footer className="site-footer"><div className="site-container footer-inner"><a className="site-brand" href="/" aria-label="NetSentinel AI home"><BrandMark /><span>NetSentinel<span className="brand-ai"> AI</span></span></a><p>Detect. Diagnose. Explain. Recover. Verify.</p><span>Network Intelligence Observatory</span></div></footer>
    </div>
  );
}

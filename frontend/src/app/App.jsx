export default function App() {
  return (
    <div className="app">
      <header className="header">
        <a className="brand" href="/">PeerStack<span aria-hidden="true">.</span></a>
        <a className="nav-link" href="#how-it-works">How it works</a>
      </header>
      <main>
        <section className="hero">
          <p className="eyebrow">Your next collaboration starts here</p>
          <h1>Find people who<br />love to build.</h1>
          <p className="intro">
            Meet developers who share your skills and interests.
            Find someone nearby, start a conversation, and build something together.
          </p>
          <a className="button" href="#how-it-works">Explore PeerStack</a>
        </section>
        <section className="features" id="how-it-works" aria-label="How PeerStack works">
          <article><h2>Find your people</h2><p>Discover developers through shared skills, experience and education.</p></article>
          <article><h2>Connect nearby</h2><p>Choose a distance that works for you and meet people in your area.</p></article>
          <article><h2>Build a connection</h2><p>Send a request and start chatting when you both connect.</p></article>
        </section>
      </main>
      <footer>PeerStack · A community for developers</footer>
    </div>
  );
}

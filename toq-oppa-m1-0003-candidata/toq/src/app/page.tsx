import Link from 'next/link';

export default function HomePage() {
  return (
    <section className="card">
      <h1>TOQ by OPPA</h1>
      <p>
        Campainha digital sem app e sem login para quem toca. Nunca mais perca uma
        entrega. Nunca mais passe seu telefone.
      </p>
      <p>
        <Link className="button" href="/dashboard">
          Entrar no painel
        </Link>
      </p>
    </section>
  );
}

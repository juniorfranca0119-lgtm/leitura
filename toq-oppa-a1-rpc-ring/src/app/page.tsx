import Link from 'next/link';
import HomeCodeEntry from './HomeCodeEntry';

export default function HomePage() {
  return (
    <>
      <section className="card">
        <h1>TOQ by OPPA</h1>
        <p>
          Campainha digital sem app e sem login para quem toca. Nunca mais perca uma
          entrega. Nunca mais passe seu telefone.
        </p>
        <p className="hint">Como você quer entrar?</p>
      </section>

      <div className="grid" aria-label="Opções de entrada">
        <section className="card">
          <h2>Proprietário</h2>
          <p>Entre para gerenciar suas campainhas e responder quem tocar.</p>
          <p>
            <Link className="button" href="/dashboard">
              Entrar no painel
            </Link>
          </p>
        </section>

        <section className="card">
          <h2>Visitante</h2>
          <p>Escaneie o QR Code da casa ou digite o código da campainha. Sem conta.</p>
          <HomeCodeEntry role="visitor" label="Tocar como visitante" />
        </section>

        <section className="card">
          <h2>Entregador</h2>
          <p>Escaneie o QR Code da casa ou digite o código. Sem conta, identificado como entrega.</p>
          <HomeCodeEntry role="courier" label="Tocar como entregador" />
        </section>
      </div>
    </>
  );
}

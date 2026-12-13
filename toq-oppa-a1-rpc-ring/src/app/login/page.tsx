import LoginForm from './LoginForm';

export const dynamic = 'force-dynamic';

export default async function LoginPage({
  searchParams,
}: {
  searchParams: Promise<{ next?: string; erro?: string }>;
}) {
  const params = await searchParams;
  return (
    <section className="card">
      <h1>Entrar</h1>
      <p>Acesse o painel da sua campainha TOQ.</p>
      {params.erro ? (
        <p className="error" role="alert">
          O link de acesso não funcionou ou expirou. Peça um novo link abaixo.
        </p>
      ) : null}
      <LoginForm next={params.next ?? '/dashboard'} />
    </section>
  );
}

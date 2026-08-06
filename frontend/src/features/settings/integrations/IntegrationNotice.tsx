export function IntegrationNotice({ service, title, description }: { service: string; title: string; description: string }) {
  return (
    <section className="mt-8 border-2 border-line bg-surface p-5 shadow-[5px_5px_0_var(--theme-line)] sm:p-6">
      <p className="text-[11px] font-black uppercase tracking-[0.16em] text-accent">{service}</p>
      <h3 className="mt-2 text-lg font-black">{title}</h3>
      <p className="mt-3 font-sans text-sm leading-6 text-content-muted">{description}</p>
    </section>
  );
}

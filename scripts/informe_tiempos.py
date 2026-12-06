"""Muestra cuánto tarda Jarvis en cada etapa (Fase 1 de Jarvis 2.0).

Uso:  .venv\\Scripts\\python scripts\\informe_tiempos.py   (o haz doble clic con Python instalado)
Lee %LOCALAPPDATA%\\Jarvis\\tiempos.jsonl, que Jarvis llena solo mientras lo usas.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from jarvis.nucleo import tiempos  # noqa: E402

NOMBRES = dict(tiempos.NOMBRES)


def main():
    r = tiempos.resumen(ultimas=200)
    n = r.pop("_ordenes")
    if not n:
        print("Todavía no hay tiempos guardados. Usa Jarvis un rato y vuelve a ejecutar este informe.")
        return
    print(f"Últimas {n} órdenes medidas\n")
    print(f"{'Etapa':28} {'Normal':>8} {'Lenta (p90)':>12} {'Veces':>6}")
    for etapa, v in r.items():
        print(f"{NOMBRES.get(etapa, etapa):28} {v['mediana']:>7.2f}s {v['p90']:>11.2f}s {v['n']:>6}")
    print("\nÚltimas 10 órdenes:")
    for d in tiempos.leer(10):
        etapas = ", ".join(f"{k} {d[k]:.2f}s" for k in (*tiempos.ETAPAS, "primera_frase") if k in d)
        print(f"- [{d.get('ruta', '?')}] {d.get('texto', '')[:50]!r}: {etapas}")
    print("\nCopia este informe y pégalo en el hilo de Jarvis para ajustar lo que más tarda.")


if __name__ == "__main__":
    main()

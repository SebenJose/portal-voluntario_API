package portal_voluntario.repository.projection;

/** Total de inscrições por oportunidade, calculado em uma única consulta agrupada. */
public interface TotalPorOportunidade {
    Long getOportunidadeId();

    long getTotal();
}

package br.edu.ifgoiano.smartgrid.dao;

import br.edu.ifgoiano.smartgrid.model.BandeiraTarifaria;
import br.edu.ifgoiano.smartgrid.model.MedidorIndustrial;
import br.edu.ifgoiano.smartgrid.model.MedidorInteligente;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Classe de Acesso a Dados (DAO) responsável pela persistência de
 * {@link MedidorIndustrial} no banco de dados H2 via JDBC.
 * <p>
 * Implementa as operações de criação de esquema e CRUD completo utilizando
 * {@link PreparedStatement} para prevenção contra SQL Injection e controle
 * manual de transações ({@code commit} / {@code rollback}) para garantir a
 * atomicidade entre a tabela base {@code medidor} e a tabela especializada
 * {@code medidor_industrial}.
 *
 * <pre>
 * ConsumoDAOJBC dao = new ConsumoDAOJBC();
 * dao.criarTabelas();
 * dao.salvar(medidorIndustrial);
 * List&lt;MedidorIndustrial&gt; todos = dao.buscarTodos();
 * </pre>
 *
 * @author Henrique Gabriel Barbosa Guida Rodrigues
 * @version 1.1
 */
public class ConsumoDAOJBC {

    private final String nomeBanco;

    /**
     * Cria um DAO conectado ao banco H2 padrão ({@value ConnectionFactory#BANCO_PADRAO}).
     */
    public ConsumoDAOJBC() {
        this(ConnectionFactory.BANCO_PADRAO);
    }

    /**
     * Cria um DAO conectado a um banco H2 específico (útil para testes isolados).
     *
     * @param nomeBanco nome do banco H2 em memória
     */
    public ConsumoDAOJBC(String nomeBanco) {
        if (nomeBanco == null || !nomeBanco.matches("[A-Za-z0-9_]+")) {
            throw new IllegalArgumentException("Nome de banco inválido: " + nomeBanco);
        }
        this.nomeBanco = nomeBanco;
    }

    private Connection abrirConexao() throws SQLException {
        return ConnectionFactory.getConnection(nomeBanco);
    }

    /**
     * Cria as tabelas {@code medidor} (superclasse) e {@code medidor_industrial}
     * (subclasse com chave estrangeira) no banco de dados H2, caso ainda não existam.
     *
     * @throws RuntimeException se ocorrer uma falha de SQL durante a criação das tabelas
     */
    public void criarTabelas() {
        String sqlMedidor = "CREATE TABLE IF NOT EXISTS medidor ("
                + "mac_address VARCHAR(17) PRIMARY KEY, "
                + "endereco VARCHAR(150) NOT NULL, "
                + "tensao_atual DOUBLE NOT NULL, "
                + "status_operacional VARCHAR(20) NOT NULL"
                + ")";

        String sqlIndustrial = "CREATE TABLE IF NOT EXISTS medidor_industrial ("
                + "mac_address VARCHAR(17) PRIMARY KEY, "
                + "consumo_kwh DOUBLE NOT NULL, "
                + "fator_demanda DOUBLE NOT NULL, "
                + "bandeira_tarifaria VARCHAR(20) NOT NULL, "
                + "FOREIGN KEY (mac_address) REFERENCES medidor(mac_address)"
                + ")";

        try (Connection conn = abrirConexao();
                Statement stmt = conn.createStatement()) {
            stmt.execute(sqlMedidor);
            stmt.execute(sqlIndustrial);
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao criar tabelas no banco H2: " + e.getMessage(), e);
        }
    }

    /**
     * Persiste um {@link MedidorIndustrial} no banco de dados dentro de uma
     * transação única.
     * <p>
     * Insere primeiro os dados gerais na tabela {@code medidor} e, em seguida,
     * os dados específicos na tabela {@code medidor_industrial}. Caso qualquer
     * uma das inserções falhe, é executado {@code rollback} para manter a
     * integridade referencial.
     *
     * @param medidor instância de {@link MedidorIndustrial} a ser cadastrada
     * @throws IllegalArgumentException se o medidor ou sua bandeira forem nulos
     * @throws RuntimeException         se ocorrer erro de SQL durante a inserção
     */
    public void salvar(MedidorIndustrial medidor) {
        if (medidor == null) {
            throw new IllegalArgumentException("O medidor industrial não pode ser nulo.");
        }
        if (medidor.getBandeira() == null) {
            throw new IllegalArgumentException("A bandeira tarifária do medidor não pode ser nula.");
        }

        String sqlMedidor = "INSERT INTO medidor (mac_address, endereco, tensao_atual, status_operacional) VALUES (?, ?, ?, ?)";
        String sqlIndustrial = "INSERT INTO medidor_industrial (mac_address, consumo_kwh, fator_demanda, bandeira_tarifaria) VALUES (?, ?, ?, ?)";

        Connection conn = null;
        try {
            conn = abrirConexao();
            conn.setAutoCommit(false);

            try (PreparedStatement stmtMedidor = conn.prepareStatement(sqlMedidor)) {
                stmtMedidor.setString(1, medidor.getMacAddress());
                stmtMedidor.setString(2, medidor.getEndereco());
                stmtMedidor.setDouble(3, medidor.getTensaoAtual());
                stmtMedidor.setString(4, medidor.getStatusOperacional());
                stmtMedidor.executeUpdate();
            }

            try (PreparedStatement stmtIndustrial = conn.prepareStatement(sqlIndustrial)) {
                stmtIndustrial.setString(1, medidor.getMacAddress());
                stmtIndustrial.setDouble(2, medidor.getConsumoKwh());
                stmtIndustrial.setDouble(3, medidor.getFatorDemandaContratada());
                stmtIndustrial.setString(4, medidor.getBandeira().name());
                stmtIndustrial.executeUpdate();
            }

            conn.commit();
        } catch (SQLException e) {
            desfazerTransacao(conn);
            throw new RuntimeException("Erro ao salvar medidor industrial: " + e.getMessage(), e);
        } finally {
            fecharConexao(conn);
        }
    }

    /**
     * Consulta e retorna todos os medidores industriais cadastrados no banco,
     * realizando {@code INNER JOIN} entre as tabelas {@code medidor} e
     * {@code medidor_industrial}, restaurando também a tensão e o status
     * operacional persistidos.
     *
     * @return lista de {@link MedidorIndustrial} (vazia caso não haja registros)
     * @throws RuntimeException se ocorrer erro de SQL durante a consulta
     */
    public List<MedidorIndustrial> buscarTodos() {
        List<MedidorIndustrial> medidores = new ArrayList<>();

        String sql = "SELECT m.mac_address, m.endereco, m.tensao_atual, m.status_operacional, "
                + "mi.consumo_kwh, mi.fator_demanda, mi.bandeira_tarifaria "
                + "FROM medidor m "
                + "INNER JOIN medidor_industrial mi ON m.mac_address = mi.mac_address";

        try (Connection conn = abrirConexao();
                PreparedStatement stmt = conn.prepareStatement(sql);
                ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                medidores.add(mapearMedidor(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao listar medidores industriais: " + e.getMessage(), e);
        }

        return medidores;
    }

    /**
     * Busca um {@link MedidorIndustrial} específico a partir do seu endereço MAC.
     *
     * @param macAddress endereço MAC único do medidor (ex.: {@code "00:1B:44:11:3A:B7"})
     * @return o {@link MedidorIndustrial} correspondente, ou {@code null} se não encontrado
     * @throws RuntimeException se ocorrer erro de SQL durante a busca
     */
    public MedidorIndustrial buscarPorMac(String macAddress) {
        String sql = "SELECT m.mac_address, m.endereco, m.tensao_atual, m.status_operacional, "
                + "mi.consumo_kwh, mi.fator_demanda, mi.bandeira_tarifaria "
                + "FROM medidor m "
                + "INNER JOIN medidor_industrial mi ON m.mac_address = mi.mac_address "
                + "WHERE m.mac_address = ?";

        try (Connection conn = abrirConexao();
                PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, macAddress);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapearMedidor(rs);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao buscar medidor pelo MAC " + macAddress + ": " + e.getMessage(), e);
        }

        return null;
    }

    /**
     * Atualiza o consumo em kWh e a bandeira tarifária de um medidor industrial
     * já cadastrado no banco de dados.
     *
     * @param macAddress            endereço MAC do medidor a ser atualizado
     * @param novoConsumo           novo valor de consumo mensal em kWh
     * @param novaBandeiraTarifaria nova {@link BandeiraTarifaria} vigente
     * @throws IllegalArgumentException se a bandeira for nula
     * @throws RuntimeException         se ocorrer erro de SQL durante a atualização
     */
    public void atualizarConsumo(String macAddress, double novoConsumo, BandeiraTarifaria novaBandeiraTarifaria) {
        if (novaBandeiraTarifaria == null) {
            throw new IllegalArgumentException("A nova bandeira tarifária não pode ser nula.");
        }
        String sql = "UPDATE medidor_industrial SET consumo_kwh = ?, bandeira_tarifaria = ? WHERE mac_address = ?";

        try (Connection conn = abrirConexao();
                PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setDouble(1, novoConsumo);
            stmt.setString(2, novaBandeiraTarifaria.name());
            stmt.setString(3, macAddress);
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao atualizar consumo do MAC " + macAddress + ": " + e.getMessage(), e);
        }
    }

    /**
     * Atualiza o status operacional (disjuntor virtual) de um medidor na tabela {@code medidor}.
     *
     * @param macAddress endereço MAC do medidor
     * @param novoStatus {@link MedidorInteligente#STATUS_ATIVO} ou {@link MedidorInteligente#STATUS_DESLIGADO}
     * @throws IllegalArgumentException se o status for inválido
     * @throws RuntimeException         se ocorrer erro de SQL durante a atualização
     */
    public void atualizarStatusOperacional(String macAddress, String novoStatus) {
        if (!MedidorInteligente.STATUS_ATIVO.equals(novoStatus)
                && !MedidorInteligente.STATUS_DESLIGADO.equals(novoStatus)) {
            throw new IllegalArgumentException("Status operacional inválido: " + novoStatus);
        }
        String sql = "UPDATE medidor SET status_operacional = ? WHERE mac_address = ?";

        try (Connection conn = abrirConexao();
                PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, novoStatus);
            stmt.setString(2, macAddress);
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao atualizar status do MAC " + macAddress + ": " + e.getMessage(), e);
        }
    }

    /**
     * Remove um medidor industrial do banco de dados dentro de uma transação única,
     * excluindo primeiro o registro da tabela filha {@code medidor_industrial} e
     * em seguida da tabela pai {@code medidor}.
     *
     * @param macAddress endereço MAC do medidor a remover
     * @return {@code true} se o medidor existia e foi removido; {@code false} caso contrário
     * @throws RuntimeException se ocorrer erro de SQL durante a remoção
     */
    public boolean deletar(String macAddress) {
        String sqlIndustrial = "DELETE FROM medidor_industrial WHERE mac_address = ?";
        String sqlMedidor = "DELETE FROM medidor WHERE mac_address = ?";

        Connection conn = null;
        try {
            conn = abrirConexao();
            conn.setAutoCommit(false);

            try (PreparedStatement stmtIndustrial = conn.prepareStatement(sqlIndustrial)) {
                stmtIndustrial.setString(1, macAddress);
                stmtIndustrial.executeUpdate();
            }

            int removidos;
            try (PreparedStatement stmtMedidor = conn.prepareStatement(sqlMedidor)) {
                stmtMedidor.setString(1, macAddress);
                removidos = stmtMedidor.executeUpdate();
            }

            conn.commit();
            return removidos > 0;
        } catch (SQLException e) {
            desfazerTransacao(conn);
            throw new RuntimeException("Erro ao remover medidor industrial " + macAddress + ": " + e.getMessage(), e);
        } finally {
            fecharConexao(conn);
        }
    }

    private static MedidorIndustrial mapearMedidor(ResultSet rs) throws SQLException {
        MedidorIndustrial medidor = new MedidorIndustrial(
                rs.getString("mac_address"),
                rs.getString("endereco"),
                rs.getDouble("consumo_kwh"),
                rs.getDouble("fator_demanda"),
                BandeiraTarifaria.valueOf(rs.getString("bandeira_tarifaria")));
        medidor.setTensaoAtual(rs.getDouble("tensao_atual"));
        if (MedidorInteligente.STATUS_DESLIGADO.equals(rs.getString("status_operacional"))) {
            medidor.desligarDisjuntorVirtual();
        }
        return medidor;
    }

    private static void desfazerTransacao(Connection conn) {
        if (conn != null) {
            try {
                conn.rollback();
            } catch (SQLException rollbackException) {
                rollbackException.printStackTrace();
            }
        }
    }

    private static void fecharConexao(Connection conn) {
        if (conn != null) {
            try {
                conn.setAutoCommit(true);
                conn.close();
            } catch (SQLException closeException) {
                closeException.printStackTrace();
            }
        }
    }
}

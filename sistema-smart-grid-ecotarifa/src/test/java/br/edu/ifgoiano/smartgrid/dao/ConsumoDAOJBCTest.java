package br.edu.ifgoiano.smartgrid.dao;

import br.edu.ifgoiano.smartgrid.model.BandeiraTarifaria;
import br.edu.ifgoiano.smartgrid.model.MedidorIndustrial;
import br.edu.ifgoiano.smartgrid.model.MedidorInteligente;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsumoDAOJBCTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private ConsumoDAOJBC dao;

    @BeforeEach
    void setUp() {
        dao = new ConsumoDAOJBC("smartgrid_test_" + SEQ.incrementAndGet());
        dao.criarTabelas();
    }

    @Test
    void deveSalvarEBuscarMedidorComTensaoEStatusOperacional() {
        MedidorIndustrial original = new MedidorIndustrial(
                "AA:BB:CC:10:20:30", "Distrito Industrial", 1500.0, 1.25, BandeiraTarifaria.AMARELA);
        original.setTensaoAtual(225.5);
        original.desligarDisjuntorVirtual();

        dao.salvar(original);

        MedidorIndustrial carregado = dao.buscarPorMac("AA:BB:CC:10:20:30");
        assertNotNull(carregado);
        assertEquals("Distrito Industrial", carregado.getEndereco());
        assertEquals(1500.0, carregado.getConsumoKwh(), 0.001);
        assertEquals(1.25, carregado.getFatorDemandaContratada(), 0.001);
        assertEquals(BandeiraTarifaria.AMARELA, carregado.getBandeira());
        assertEquals(225.5, carregado.getTensaoAtual(), 0.001);
        assertEquals(MedidorInteligente.STATUS_DESLIGADO, carregado.getStatusOperacional());
        assertFalse(carregado.isAtivo());
    }

    @Test
    void deveAtualizarConsumoBandeiraEStatusOperacional() {
        MedidorIndustrial medidor = new MedidorIndustrial(
                "AA:BB:CC:10:20:31", "Galpão 2", 800.0, 1.1, BandeiraTarifaria.VERDE);
        dao.salvar(medidor);

        dao.atualizarConsumo("AA:BB:CC:10:20:31", 1200.0, BandeiraTarifaria.VERMELHA);
        dao.atualizarStatusOperacional("AA:BB:CC:10:20:31", MedidorInteligente.STATUS_DESLIGADO);

        MedidorIndustrial atualizado = dao.buscarPorMac("AA:BB:CC:10:20:31");
        assertNotNull(atualizado);
        assertEquals(1200.0, atualizado.getConsumoKwh(), 0.001);
        assertEquals(BandeiraTarifaria.VERMELHA, atualizado.getBandeira());
        assertFalse(atualizado.isAtivo());
    }

    @Test
    void deveDeletarMedidorDeAmbasAsTabelas() {
        MedidorIndustrial medidor = new MedidorIndustrial(
                "AA:BB:CC:10:20:32", "Galpão 3", 950.0, 1.0, BandeiraTarifaria.VERDE);
        dao.salvar(medidor);

        assertTrue(dao.deletar("AA:BB:CC:10:20:32"));
        assertFalse(dao.deletar("AA:BB:CC:10:20:32"));
        assertNull(dao.buscarPorMac("AA:BB:CC:10:20:32"));
        assertTrue(dao.buscarTodos().isEmpty());
    }

    @Test
    void deveLancarExcecaoAoSalvarMacDuplicadoEManterConsistencia() {
        MedidorIndustrial m1 = new MedidorIndustrial(
                "AA:BB:CC:10:20:33", "Galpão 4", 500.0, 1.0, BandeiraTarifaria.VERDE);
        MedidorIndustrial m2 = new MedidorIndustrial(
                "AA:BB:CC:10:20:33", "Outro Endereço", 700.0, 1.5, BandeiraTarifaria.VERMELHA);

        dao.salvar(m1);
        assertThrows(RuntimeException.class, () -> dao.salvar(m2));

        List<MedidorIndustrial> todos = dao.buscarTodos();
        assertEquals(1, todos.size());
        assertEquals("Galpão 4", todos.get(0).getEndereco());
    }
}

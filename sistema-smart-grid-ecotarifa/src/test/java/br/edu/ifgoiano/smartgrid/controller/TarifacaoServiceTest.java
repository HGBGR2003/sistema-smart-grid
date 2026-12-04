package br.edu.ifgoiano.smartgrid.controller;

import br.edu.ifgoiano.smartgrid.dao.ConsumoDAOJBC;
import br.edu.ifgoiano.smartgrid.exception.RegraTarifacaoException;
import br.edu.ifgoiano.smartgrid.model.BandeiraTarifaria;
import br.edu.ifgoiano.smartgrid.model.CalculadoraTarifaria;
import br.edu.ifgoiano.smartgrid.model.MedidorIndustrial;
import br.edu.ifgoiano.smartgrid.model.MedidorInteligente;
import br.edu.ifgoiano.smartgrid.model.MedidorResidencial;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TarifacaoServiceTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private TarifacaoService service;

    @BeforeEach
    void setUp() {
        ConsumoDAOJBC dao = new ConsumoDAOJBC("service_test_" + SEQ.incrementAndGet());
        service = new TarifacaoService(dao);
        service.inicializarBanco();
    }

    @Test
    void deveFiltrarSomarEAgruparComStreamsAPI() throws RegraTarifacaoException {
        MedidorIndustrial ind1 = new MedidorIndustrial("AA:00:00:00:00:01", "Ind 1", 2000.0, 1.0, BandeiraTarifaria.VERMELHA);
        MedidorIndustrial ind2 = new MedidorIndustrial("AA:00:00:00:00:02", "Ind 2", 1000.0, 1.0, BandeiraTarifaria.VERDE);
        ind2.desligarDisjuntorVirtual();

        MedidorResidencial res1 = new MedidorResidencial("BB:00:00:00:00:01", "Res 1", 200.0, 350.0, BandeiraTarifaria.VERDE);
        MedidorResidencial res2 = new MedidorResidencial("BB:00:00:00:00:02", "Res 2", 100.0, 0.0, BandeiraTarifaria.VERDE);

        List<MedidorIndustrial> industriais = List.of(ind1, ind2);
        List<MedidorResidencial> residenciais = List.of(res1, res2);
        List<MedidorInteligente> todos = List.of(ind1, ind2, res1, res2);

        assertEquals(3, service.filtrarAtivos(todos).size());
        assertEquals(2, service.filtrarPorTipo(todos, "industrial").size());
        assertEquals(1, service.filtrarIndustriaisPorBandeira(industriais, BandeiraTarifaria.VERMELHA).size());
        assertEquals(1, service.filtrarProssumidores(residenciais).size());
        assertEquals(3000.0, service.somarConsumoIndustrialKwh(industriais), 0.001);
        assertEquals(150.0, service.somarCreditosSolaresKwh(residenciais), 0.001);

        Map<BandeiraTarifaria, Double> porBandeira = service.agruparConsumoIndustrialPorBandeira(industriais);
        assertEquals(2000.0, porBandeira.get(BandeiraTarifaria.VERMELHA), 0.001);
        assertEquals(1000.0, porBandeira.get(BandeiraTarifaria.VERDE), 0.001);

        assertTrue(service.buscarMaiorConsumidorIndustrial(industriais).isPresent());
        assertEquals("AA:00:00:00:00:01", service.buscarMaiorConsumidorIndustrial(industriais).get().getMacAddress());

        // ind1: 2000 * 0.50 * 1.5 * 1.0 = 1500.00 | res1: 0.00 | res2: 100 * 0.65 * 1.0 = 65.00
        List<CalculadoraTarifaria> faturaveis = List.of(ind1, res1, res2);
        assertEquals(new BigDecimal("1565.00"), service.calcularFaturaTotal(faturaveis));
    }

    @Test
    void deveCompararTodasAsBandeirasParaUmMedidorIndustrial() throws RegraTarifacaoException {
        MedidorIndustrial ind = new MedidorIndustrial("AA:00:00:00:00:03", "Ind 3", 1000.0, 1.0, BandeiraTarifaria.VERDE);
        Map<BandeiraTarifaria, BigDecimal> comparativo = service.compararBandeiras(ind);

        assertEquals(new BigDecimal("500.00"), comparativo.get(BandeiraTarifaria.VERDE));
        assertEquals(new BigDecimal("600.00"), comparativo.get(BandeiraTarifaria.AMARELA));
        assertEquals(new BigDecimal("750.00"), comparativo.get(BandeiraTarifaria.VERMELHA));
    }
}

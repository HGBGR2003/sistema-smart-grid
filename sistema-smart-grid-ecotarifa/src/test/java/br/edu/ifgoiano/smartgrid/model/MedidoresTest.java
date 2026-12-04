package br.edu.ifgoiano.smartgrid.model;

import br.edu.ifgoiano.smartgrid.exception.RegraTarifacaoException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MedidoresTest {

    @Test
    void deveCalcularFaturaResidencialComNetMetering() throws RegraTarifacaoException {
        MedidorResidencial medidor = new MedidorResidencial(
                "AA:BB:CC:11:22:33", "Rua A, 10", 300.0, 100.0, BandeiraTarifaria.AMARELA);

        // saldo = 200 kWh * 0.65 * 1.2 = 156.00
        assertEquals(200.0, medidor.getSaldoLiquidoKwh(), 0.001);
        assertEquals(0.0, medidor.getCreditosKwh(), 0.001);
        assertEquals("A PAGAR", medidor.getStatusFatura());
        assertTrue(medidor.isProssumidor());
        assertEquals(156.0, medidor.calcularValorFatura(), 0.001);
    }

    @Test
    void deveZerarFaturaEGerarCreditosQuandoInjecaoSuperaConsumo() throws RegraTarifacaoException {
        MedidorResidencial medidor = new MedidorResidencial(
                "AA:BB:CC:11:22:34", "Rua B, 20", 200.0, 280.0, BandeiraTarifaria.VERMELHA);

        assertEquals(0.0, medidor.calcularValorFatura(), 0.001);
        assertEquals(80.0, medidor.getCreditosKwh(), 0.001);
        assertEquals("CRÉDITO", medidor.getStatusFatura());
    }

    @Test
    void deveCalcularFaturaIndustrialComFatorDeDemandaEBandeira() throws RegraTarifacaoException {
        MedidorIndustrial medidor = new MedidorIndustrial(
                "AA:BB:CC:99:88:77", "Distrito Industrial", 1000.0, 1.2, BandeiraTarifaria.VERMELHA);

        // 1000 * 0.50 * 1.5 * 1.2 = 900.00
        assertEquals(900.0, medidor.calcularValorFatura(), 0.001);
        assertEquals("INDUSTRIAL", medidor.getTipoConsumidor());
    }

    @Test
    void deveLancarRegraTarifacaoExceptionQuandoDisjuntorDesligadoOuTensaoForaDaFaixa() {
        MedidorIndustrial desligado = new MedidorIndustrial(
                "AA:BB:CC:00:00:01", "Galpão 1", 500.0, 1.1, BandeiraTarifaria.VERDE);
        desligado.desligarDisjuntorVirtual();
        assertThrows(RegraTarifacaoException.class, desligado::calcularValorFatura);

        MedidorResidencial tensaoAlta = new MedidorResidencial(
                "AA:BB:CC:00:00:02", "Casa 2", 200.0, BandeiraTarifaria.VERDE);
        tensaoAlta.setTensaoAtual(260.0);
        assertThrows(RegraTarifacaoException.class, tensaoAlta::calcularValorFatura);
    }

    @Test
    void deveValidarEntradasInvalidasNaTarifacao() {
        MedidorIndustrial fatorZero = new MedidorIndustrial(
                "AA:BB:CC:00:00:03", "Galpão 3", 500.0, 0.0, BandeiraTarifaria.VERDE);
        assertThrows(RegraTarifacaoException.class, fatorZero::calcularValorFatura);

        MedidorResidencial consumoNegativo = new MedidorResidencial(
                "AA:BB:CC:00:00:04", "Casa 4", -10.0, BandeiraTarifaria.VERDE);
        assertThrows(RegraTarifacaoException.class, consumoNegativo::calcularValorFatura);
    }

    @Test
    void deveRegistrarCurvaDeCargaEIdentificarHorarioDePico() {
        MedidorResidencial medidor = new MedidorResidencial(
                "AA:BB:CC:00:00:05", "Casa 5", 150.0, BandeiraTarifaria.VERDE);
        medidor.registrarConsumoHorario(8, 1.5);
        medidor.registrarConsumoHorario(19, 4.2);
        medidor.registrarConsumoHorario(19, 0.8);

        assertEquals(6.5, medidor.getConsumoTotalCurva(), 0.001);
        assertEquals(Optional.of(19), medidor.getHorarioDePico());
    }

    @Test
    void deveZerarCampoTransientAposSerializacao() throws Exception {
        MedidorResidencial original = new MedidorResidencial(
                "AA:BB:CC:00:00:06", "Casa 6", 150.0, BandeiraTarifaria.VERDE);
        original.setTempoRespostaPingMs(42L);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(original);
        }

        MedidorResidencial desserializado;
        try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(baos.toByteArray()))) {
            desserializado = (MedidorResidencial) ois.readObject();
        }

        assertEquals(original, desserializado);
        assertEquals(0L, desserializado.getTempoRespostaPingMs());
    }

    @Test
    void deveConverterBandeiraIgnorandoEspacosEMaiusculas() {
        assertEquals(BandeiraTarifaria.VERMELHA, BandeiraTarifaria.deNome("  vermelha "));
        assertEquals(20, BandeiraTarifaria.AMARELA.getPercentualAcrescimo());
        assertFalse(BandeiraTarifaria.VERDE.isBandeiraDeAlerta());
        assertTrue(BandeiraTarifaria.VERMELHA.isBandeiraDeAlerta());
    }
}

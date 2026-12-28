package fi.vm.sade.service.valintaperusteet.service.impl;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import fi.vm.sade.service.valintaperusteet.dao.HakukohdeViiteDAO;
import fi.vm.sade.service.valintaperusteet.service.ValintaperusteService;
import fi.vm.sade.service.valintaperusteet.util.SiirtotiedostoS3Client;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(SiirtotiedostoServiceImpl.class)
class SiirtotiedostoServiceImplTest {

  @Autowired private SiirtotiedostoServiceImpl siirtotiedostoService;

  @MockitoBean private HakukohdeViiteDAO hakukohdeViiteDAO;
  @MockitoBean private ValintaperusteService valintaperusteService;
  @MockitoBean private SiirtotiedostoS3Client siirtotiedostoS3Client;

  @Test
  void samanAjonMolemmatSiirtotiedostotSaavatEnnenHakuaLuetunAloitusajan() {
    LocalDateTime alku = LocalDateTime.of(2026, 12, 8, 10, 0);
    LocalDateTime loppu = alku.plusHours(1);
    AtomicLong haunAloitusaika = new AtomicLong();
    when(hakukohdeViiteDAO.findNewOrChangedHakukohdeOids(alku, loppu))
        .thenAnswer(
            kutsu -> {
              long haunAlku = System.currentTimeMillis();
              haunAloitusaika.set(haunAlku);
              // Haun jälkeen luettu aikaleima ei saa mahtua ajon aloitusväliin.
              await()
                  .pollInSameThread()
                  .pollInterval(Duration.ofMillis(1))
                  .atMost(Duration.ofSeconds(2))
                  .until(() -> System.currentTimeMillis() > haunAlku);
              return List.of("1.2.246.562.20.00000000001", "1.2.246.562.20.00000000002");
            });
    when(siirtotiedostoS3Client.getMaxHakukohdeCountInFile()).thenReturn(1);

    long ennenAjoa = System.currentTimeMillis();
    siirtotiedostoService.createSiirtotiedostot(alku, loppu);

    ArgumentCaptor<Long> aikaleimat = ArgumentCaptor.forClass(Long.class);
    verify(siirtotiedostoS3Client, times(2))
        .createSiirtotiedosto(anyList(), anyString(), anyInt(), aikaleimat.capture());
    List<Long> tallennusajat = aikaleimat.getAllValues();
    long ajonAloitusaika = tallennusajat.get(0);
    long toisenTallennuksenAika = tallennusajat.get(1);
    assertEquals(ajonAloitusaika, toisenTallennuksenAika);
    assertTrue(ajonAloitusaika >= ennenAjoa && ajonAloitusaika <= haunAloitusaika.get());
  }
}

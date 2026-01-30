package pharmacie.service;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import pharmacie.dao.CommandeRepository;
import pharmacie.dao.LigneRepository;
import pharmacie.dao.MedicamentRepository;

@SpringBootTest
@Transactional // Rollback after each test
class CommandeServiceTest {

    @Autowired
    private CommandeService service;
    @Autowired
    private LigneRepository ligneDao;
    @Autowired
    private MedicamentRepository medicamentDao;
    @Autowired
    private CommandeRepository commandeDao;

    // Data from test_data.sql
    private static final int COMMANDE_EN_COURS = 99998;
    private static final int COMMANDE_ENVOYEE = 99999;
    private static final int MED_DISPO_LARGE_STOCK = 93; // Stock 100, Commande 0
    private static final int MED_INDISPONIBLE = 97;
    private static final int MED_EN_COMMANDE = 98; // Stock 26, Commande 20. Ligne existent dans 99998 avec qte 16.

    @Test
    void testAjouterLigneNouveauMedicamentOk() {
        int quantite = 10;
        var ligne = service.ajouterLigne(COMMANDE_EN_COURS, MED_DISPO_LARGE_STOCK, quantite);

        assertNotNull(ligne.getId());
        assertEquals(quantite, ligne.getQuantite());
        assertEquals(MED_DISPO_LARGE_STOCK, ligne.getMedicament().getReference());

        // Verif mise à jour medicament
        var med = medicamentDao.findById(MED_DISPO_LARGE_STOCK).orElseThrow();
        assertEquals(quantite, med.getUnitesCommandees(), "Les unités commandées doivent être mises à jour");
    }

    @Test
    void testAjouterLigneMedicamentExistantOk() {
        // Dans 99998, il y a déjà medicament 98 avec qté 16.
        // Med 98: Stock 26, Commande 20.
        // On ajoute 5. Total Commande = 20 + 5 = 25 <= 26. OK.
        int ajout = 5;

        var medAvant = medicamentDao.findById(MED_EN_COMMANDE).orElseThrow();
        int cmdAvant = medAvant.getUnitesCommandees();

        var ligne = service.ajouterLigne(COMMANDE_EN_COURS, MED_EN_COMMANDE, ajout);

        // Verif ligne existante mise à jour
        assertEquals(16 + ajout, ligne.getQuantite());

        // Verif medicament
        var medApres = medicamentDao.findById(MED_EN_COMMANDE).orElseThrow();
        assertEquals(cmdAvant + ajout, medApres.getUnitesCommandees());
    }

    @Test
    void testAjouterLigneCommandeEnvoyeeKo() {
        assertThrows(IllegalStateException.class, () -> {
            service.ajouterLigne(COMMANDE_ENVOYEE, MED_DISPO_LARGE_STOCK, 1);
        });
    }

    @Test
    void testAjouterLigneMedicamentIndisponibleKo() {
        assertThrows(IllegalStateException.class, () -> {
            service.ajouterLigne(COMMANDE_EN_COURS, MED_INDISPONIBLE, 1);
        });
    }

    @Test
    void testAjouterLigneStockInsuffisantKo() {
        // Med 98: Stock 26, Commande 20.
        // On essaie d'ajouter 7. Total Commande = 27 > Stock 26.
        assertThrows(IllegalStateException.class, () -> {
            service.ajouterLigne(COMMANDE_EN_COURS, MED_EN_COMMANDE, 7);
        });
    }

    @Test
    void testSupprimerLigneOk() {
        // On récupère la ligne existante pour 99998 et med 98
        var commande = commandeDao.findById(COMMANDE_EN_COURS).orElseThrow();
        var medicament = medicamentDao.findById(MED_EN_COMMANDE).orElseThrow();
        var ligne = ligneDao.findByCommandeAndMedicament(commande, medicament).orElseThrow();

        int quantiteLigne = ligne.getQuantite();
        int cmdAvant = medicament.getUnitesCommandees();

        service.supprimerLigne(ligne.getId());

        assertFalse(ligneDao.findById(ligne.getId()).isPresent());

        var medApres = medicamentDao.findById(MED_EN_COMMANDE).orElseThrow();
        assertEquals(cmdAvant - quantiteLigne, medApres.getUnitesCommandees());
    }

    @Test
    void testSupprimerLigneCommandeEnvoyeeKo() {
        // On récupère une ligne de la commande envoyée
        var commande = commandeDao.findById(COMMANDE_ENVOYEE).orElseThrow();
        // Une ligne existe avec le med 98 (voir test_data.sql) ou 99
        var ligne = commande.getLignes().get(0);

        assertThrows(IllegalStateException.class, () -> {
            service.supprimerLigne(ligne.getId());
        });
    }

    @Test
    void testEnregistreExpeditionOk() {
        // Commande 99998 contient Med 98 (Qté 16)
        // Med 98: Stock 26, Cmd 20.

        var commande = service.enregistreExpedition(COMMANDE_EN_COURS);

        assertNotNull(commande.getEnvoyeele());
        assertEquals(LocalDate.now(), commande.getEnvoyeele());

        // Verif Med 98
        // Stock doit decroitre de 16 -> 26 - 16 = 10
        // Cmd doit decroitre de 16 -> 20 - 16 = 4
        var med = medicamentDao.findById(MED_EN_COMMANDE).orElseThrow();
        assertEquals(10, med.getUnitesEnStock(), "Le stock doit être décrémenté");
        assertEquals(4, med.getUnitesCommandees(), "Les unités commandées doivent être décrémentées");
    }

    @Test
    void testEnregistreExpeditionDejaEnvoyeeKo() {
        assertThrows(IllegalStateException.class, () -> {
            service.enregistreExpedition(COMMANDE_ENVOYEE);
        });
    }
}

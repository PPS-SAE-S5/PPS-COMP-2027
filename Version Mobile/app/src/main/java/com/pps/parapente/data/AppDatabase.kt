package com.pps.parapente.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UtilisateurEntity::class, PiloteEntity::class, EpreuveEntity::class,
        ParametreEntity::class, BaremeEntity::class, InscriptionEntity::class, ResultatEntity::class,
        JourneeEntity::class, AtelierEntity::class, AtelierEpreuveEntity::class, HistoriquePointEntity::class,
        PlanningSuppressionEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun dao(): PpsDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /**
         * Version 3 : ajout du planning (journées, ateliers, liens atelier-épreuves).
         * Vraie migration : les données déjà présentes sur le téléphone (pilotes, épreuves, résultats...)
         * sont CONSERVÉES. Le SQL reproduit exactement ce que Room génère pour les trois nouvelles entités.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `journees` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uuid` TEXT NOT NULL, `nom` TEXT NOT NULL, `dateJournee` TEXT, `ordre` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `ateliers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uuid` TEXT NOT NULL, `journeeId` INTEGER NOT NULL, `nom` TEXT NOT NULL, `creneau` TEXT NOT NULL, `heureDebut` TEXT, `heureFin` TEXT, `lieu` TEXT, `responsable` TEXT, `ordre` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, FOREIGN KEY(`journeeId`) REFERENCES `journees`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ateliers_journeeId` ON `ateliers` (`journeeId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `atelier_epreuves` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `atelierId` INTEGER NOT NULL, `epreuveId` INTEGER NOT NULL, `ordre` INTEGER NOT NULL, FOREIGN KEY(`atelierId`) REFERENCES `ateliers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`epreuveId`) REFERENCES `epreuves`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_atelier_epreuves_atelierId` ON `atelier_epreuves` (`atelierId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_atelier_epreuves_epreuveId` ON `atelier_epreuves` (`epreuveId`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `pilotes_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `numeroLicence` TEXT NOT NULL, `nom` TEXT NOT NULL, `prenom` TEXT NOT NULL, `departement` TEXT, `poids` REAL, `email` TEXT, `anneeNaissance` INTEGER, `genre` TEXT, `updatedAt` INTEGER NOT NULL, `supabaseId` INTEGER)")
                db.execSQL("INSERT INTO `pilotes_new` (`id`, `numeroLicence`, `nom`, `prenom`, `departement`, `poids`, `email`, `anneeNaissance`, `genre`, `updatedAt`, `supabaseId`) SELECT `id`, `numeroLicence`, `nom`, `prenom`, `caserne`, `poids`, `email`, `anneeNaissance`, `genre`, `updatedAt`, `supabaseId` FROM `pilotes`")
                db.execSQL("DROP TABLE `pilotes`")
                db.execSQL("ALTER TABLE `pilotes_new` RENAME TO `pilotes`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_pilotes_numeroLicence` ON `pilotes` (`numeroLicence`)")
            }
        }

        /**
         * Version 5 (application 3.1) : numéro de pilote et catégorie, scores et comptes « à envoyer »,
         * comptes « à créer » en ligne, historique des points. Les données du téléphone sont conservées.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `utilisateurs` ADD COLUMN `aEnvoyer` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `utilisateurs` ADD COLUMN `aCreer` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `pilotes` ADD COLUMN `numeroPilote` INTEGER")
                db.execSQL("ALTER TABLE `pilotes` ADD COLUMN `categorie` TEXT NOT NULL DEFAULT 'POMPIER'")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_pilotes_numeroPilote` ON `pilotes` (`numeroPilote`)")
                // Résultats déjà présents : marqués à envoyer, comme sur PC (l'envoi est un upsert, sans doublon)
                db.execSQL("ALTER TABLE `resultats` ADD COLUMN `aEnvoyer` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE TABLE IF NOT EXISTS `historique_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uuid` TEXT NOT NULL, `dateAction` INTEGER NOT NULL, `auteur` TEXT, `auteurRole` TEXT, `piloteLicence` TEXT, `piloteNom` TEXT, `epreuveUuid` TEXT, `epreuveNom` TEXT, `categorie` TEXT, `typeAction` TEXT NOT NULL, `pointsAvant` REAL, `pointsApres` REAL, `motif` TEXT, `valeursJson` TEXT)")
            }
        }

        /** Version 6 : l'historique des points est envoyé en ligne (lignes « à envoyer », uuid unique). */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `historique_points` ADD COLUMN `aEnvoyer` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_historique_points_uuid` ON `historique_points` (`uuid`)")
            }
        }

        /**
         * Version 7 : synchronisation du planning par le bouton « Actualiser ». Journées et ateliers savent s'ils
         * sont déjà en ligne, et les suppressions faites ici sont gardées jusqu'à leur envoi. Données conservées.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `journees` ADD COLUMN `enLigne` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ateliers` ADD COLUMN `enLigne` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `planning_suppressions` (`uuid` TEXT NOT NULL, `type` TEXT NOT NULL, PRIMARY KEY(`uuid`))")
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext, AppDatabase::class.java, "pps_championnat.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    // Reste de secours pour une très vieille base (version 1) : on la recrée.
                    .fallbackToDestructiveMigration()
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Compte administrateur par défaut : admin / admin123
                            db.execSQL(
                                "INSERT INTO utilisateurs (identifiant, motDePasse, role, piloteId, actif, updatedAt) " +
                                    "VALUES ('admin', '${Securite.hacher("admin123")}', 'ADMINISTRATEUR', NULL, 1, ${System.currentTimeMillis()})"
                            )
                        }
                    })
                    .build().also { instance = it }
            }
    }
}

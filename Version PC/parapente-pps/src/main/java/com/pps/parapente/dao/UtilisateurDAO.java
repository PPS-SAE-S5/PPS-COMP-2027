package com.pps.parapente.dao;

import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;

import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UtilisateurDAO {

    public Optional<Utilisateur> trouverParIdentifiant(String identifiant) throws SQLException {
        String sql = "SELECT * FROM utilisateurs WHERE identifiant = ? AND actif = TRUE";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setString(1, identifiant);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(mapper(rs));
            }
        }
        return Optional.empty();
    }

    public List<Utilisateur> listerTous() throws SQLException {
        List<Utilisateur> liste = new ArrayList<>();
        String sql = "SELECT * FROM utilisateurs ORDER BY identifiant";
        try (Statement st = DatabaseManager.getConnection().createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) liste.add(mapper(rs));
        }
        return liste;
    }

    public void creer(Utilisateur u) throws SQLException {
        String sql = "INSERT INTO utilisateurs (identifiant, mot_de_passe, role, pilote_id, actif, a_envoyer, a_creer) VALUES (?,?,?,?,?,TRUE,TRUE)";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, u.getIdentifiant());
            ps.setString(2, u.getMotDePasseHache());
            ps.setString(3, u.getRole().name());
            if (u.getPiloteId() != null) ps.setInt(4, u.getPiloteId()); else ps.setNull(4, Types.INTEGER);
            ps.setBoolean(5, u.isActif());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) u.setId(keys.getInt(1));
            }
        }
    }

    public void definirActif(int id, boolean actif) throws SQLException {
        String sql = "UPDATE utilisateurs SET actif = ?, updated_at = CURRENT_TIMESTAMP, a_envoyer = TRUE WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setBoolean(1, actif);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    public void mettreAJourMotDePasse(int id, String nouveauHache) throws SQLException {
        String sql = "UPDATE utilisateurs SET mot_de_passe = ?, updated_at = CURRENT_TIMESTAMP, a_envoyer = TRUE WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setString(1, nouveauHache);
            ps.setInt(2, id);
            ps.executeUpdate();
        }
    }

    /** Nombre de comptes créés ou modifiés ici et pas encore envoyés en ligne */
    public int compterAEnvoyer() throws SQLException {
        try (Statement st = DatabaseManager.getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM utilisateurs WHERE a_envoyer = TRUE")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public void supprimer(int id) throws SQLException {
        String sql = "DELETE FROM utilisateurs WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    /** Vrai si un compte porte cet identifiant, actif ou non */
    public boolean existe(String identifiant) throws SQLException {
        String sql = "SELECT 1 FROM utilisateurs WHERE LOWER(TRIM(identifiant)) = LOWER(TRIM(?))";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setString(1, identifiant);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Identifiant et date de modification de chaque compte local */
    public List<CompteLocal> listerPourVerification() throws SQLException {
        List<CompteLocal> liste = new ArrayList<>();
        try (Statement st = DatabaseManager.getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT id, identifiant, updated_at, a_creer FROM utilisateurs")) {
            while (rs.next()) {
                Timestamp ts = rs.getTimestamp("updated_at");
                liste.add(new CompteLocal(rs.getInt("id"), rs.getString("identifiant"), ts != null ? ts.toInstant() : null,
                        rs.getBoolean("a_creer")));
            }
        }
        return liste;
    }

    /** Ajoute en local un compte lu en ligne, avec sa date de modification en ligne */
    public void creerDepuisEnLigne(String identifiant, String motDePasseHache, Role role, boolean actif, Instant majLe)
            throws SQLException {
        String sql = "INSERT INTO utilisateurs (identifiant, mot_de_passe, role, actif, updated_at, a_envoyer, a_creer) VALUES (?,?,?,?,?,FALSE,FALSE)";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setString(1, identifiant);
            ps.setString(2, motDePasseHache);
            ps.setString(3, role.name());
            ps.setBoolean(4, actif);
            ps.setTimestamp(5, Timestamp.from(majLe != null ? majLe : Instant.now()));
            ps.executeUpdate();
        }
    }

    /** Remplace mot de passe, rôle et statut d'un compte local par ceux lus en ligne */
    public void mettreAJourDepuisEnLigne(int id, String motDePasseHache, Role role, boolean actif, Instant majLe)
            throws SQLException {
        String sql = "UPDATE utilisateurs SET mot_de_passe = ?, role = ?, actif = ?, updated_at = ?, a_envoyer = FALSE WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setString(1, motDePasseHache);
            ps.setString(2, role.name());
            ps.setBoolean(3, actif);
            ps.setTimestamp(4, Timestamp.from(majLe != null ? majLe : Instant.now()));
            ps.setInt(5, id);
            ps.executeUpdate();
        }
    }

    /** Compte local réduit à ce qui sert à le comparer avec la base en ligne */
    public static final class CompteLocal {
        private final int id;
        private final String identifiant;
        private final Instant majLe;
        /** Créé en local et jamais envoyé en ligne */
        private final boolean aCreer;

        public CompteLocal(int id, String identifiant, Instant majLe) {
            this(id, identifiant, majLe, false);
        }

        public CompteLocal(int id, String identifiant, Instant majLe, boolean aCreer) {
            this.id = id;
            this.identifiant = identifiant;
            this.majLe = majLe;
            this.aCreer = aCreer;
        }

        public int getId() { return id; }
        public String getIdentifiant() { return identifiant; }
        public Instant getMajLe() { return majLe; }
        public boolean isACreer() { return aCreer; }
    }

    private Utilisateur mapper(ResultSet rs) throws SQLException {
        Utilisateur u = new Utilisateur();
        u.setId(rs.getInt("id"));
        u.setIdentifiant(rs.getString("identifiant"));
        u.setMotDePasseHache(rs.getString("mot_de_passe"));
        u.setRole(Role.valueOf(rs.getString("role")));
        int piloteId = rs.getInt("pilote_id");
        u.setPiloteId(rs.wasNull() ? null : piloteId);
        u.setActif(rs.getBoolean("actif"));
        return u;
    }
}

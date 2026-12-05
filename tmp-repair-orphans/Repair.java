import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

public class Repair {
    public static void main(String[] args) throws Exception {
        try (Connection c = DriverManager.getConnection(
                "jdbc:postgresql://localhost:5432/ecom360", "postgres", "postgres");
                Statement s = c.createStatement()) {
            c.setAutoCommit(false);
            ResultSet rs = s.executeQuery(
                    "SELECT b.name, bu.id::text, bu.user_id::text, bu.is_active "
                            + "FROM business_user bu "
                            + "JOIN business b ON b.id = bu.business_id "
                            + "LEFT JOIN users u ON u.id = bu.user_id "
                            + "WHERE u.id IS NULL");
            System.out.println("orphans:");
            while (rs.next()) {
                System.out.println(
                        rs.getString(1)
                                + " membership="
                                + rs.getString(2)
                                + " user="
                                + rs.getString(3)
                                + " active="
                                + rs.getBoolean(4));
            }
            rs.close();
            int stores = s.executeUpdate(
                    "DELETE FROM business_user_store WHERE business_user_id IN ("
                            + "SELECT bu.id FROM business_user bu LEFT JOIN users u ON u.id = bu.user_id "
                            + "WHERE u.id IS NULL)");
            int performers = s.executeUpdate(
                    "DELETE FROM product_performer WHERE business_user_id IN ("
                            + "SELECT bu.id FROM business_user bu LEFT JOIN users u ON u.id = bu.user_id "
                            + "WHERE u.id IS NULL)");
            int lines = s.executeUpdate(
                    "UPDATE sale_line SET performer_business_user_id = NULL "
                            + "WHERE performer_business_user_id IN ("
                            + "SELECT bu.id FROM business_user bu LEFT JOIN users u ON u.id = bu.user_id "
                            + "WHERE u.id IS NULL)");
            int members = s.executeUpdate(
                    "DELETE FROM business_user bu WHERE NOT EXISTS ("
                            + "SELECT 1 FROM users u WHERE u.id = bu.user_id)");
            s.execute(
                    "DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_constraint "
                            + "WHERE conrelid = 'business_user'::regclass AND contype = 'f' "
                            + "AND pg_get_constraintdef(oid) LIKE '%REFERENCES users%') THEN "
                            + "ALTER TABLE business_user ADD CONSTRAINT business_user_user_id_fkey "
                            + "FOREIGN KEY (user_id) REFERENCES users (id); END IF; END $$");
            c.commit();
            System.out.println(
                    "deleted stores="
                            + stores
                            + " performers="
                            + performers
                            + " cleared sale lines="
                            + lines
                            + " memberships="
                            + members);
        }
    }
}

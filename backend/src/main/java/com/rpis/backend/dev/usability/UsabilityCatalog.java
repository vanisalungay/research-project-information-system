package com.rpis.backend.dev.usability;

import java.util.List;
import java.util.Map;

/**
 * Fictional content for the usability seeder; invented names and values only, read only under the
 * {@code usability} profile. COLLEGES copies {@code src/utils/endorsementColleges.js} (the exact
 * value set the Create Proposal form and Dean scope selector share), keeping the seeder
 * independent of the frontend while producing accepted values.
 */
final class UsabilityCatalog {

    private UsabilityCatalog() {
    }

    static final List<String> COLLEGES = List.of(
            "College of Fisheries and Marine Sciences (CFMS)",
            "College of Environment and Life Sciences (CELS)",
            "College of Education and Social Sciences (CESS)",
            "College of Business and Information Technology (CBIT)",
            "Integrated Development School (IDS)");

    static final Map<String, List<String>> DEPARTMENTS = Map.of(
            COLLEGES.get(0), List.of(
                    "Department of Aquaculture",
                    "Department of Fisheries Biology",
                    "Marine Science Research Unit"),
            COLLEGES.get(1), List.of(
                    "Department of Environmental Science",
                    "Department of Biology",
                    "Institute of Life Sciences"),
            COLLEGES.get(2), List.of(
                    "Department of Education",
                    "Department of Social Sciences",
                    "Community Extension Office"),
            COLLEGES.get(3), List.of(
                    "Department of Information Technology",
                    "Department of Business Administration",
                    "Entrepreneurship Center"),
            COLLEGES.get(4), List.of(
                    "Basic Education Program",
                    "Integrated Learning Laboratory"));

    static final List<String> DESIGNATIONS = List.of(
            "Assistant Professor I",
            "Assistant Professor II",
            "Assistant Professor III",
            "Assistant Professor IV",
            "Associate Professor I",
            "Associate Professor II",
            "Associate Professor III",
            "Instructor I",
            "Instructor II",
            "Instructor III",
            "University Research Associate");

    static final Map<String, List<String>> SPECIALIZATIONS = Map.of(
            COLLEGES.get(0), List.of(
                    "Aquaculture and fisheries technology",
                    "Marine biodiversity and coastal management",
                    "Seaweed production and post-harvest processing"),
            COLLEGES.get(1), List.of(
                    "Environmental monitoring and remediation",
                    "Terrestrial ecology and conservation",
                    "Environmental public health"),
            COLLEGES.get(2), List.of(
                    "Science and mathematics education",
                    "Community development and extension",
                    "Language, culture and heritage studies"),
            COLLEGES.get(3), List.of(
                    "Information systems and data analytics",
                    "Agribusiness and entrepreneurship",
                    "Public administration and governance"),
            COLLEGES.get(4), List.of(
                    "Basic education curriculum and literacy",
                    "Indigenous knowledge and local history"));

    static final List<String> FIRST_NAMES = List.of(
            "Aileen", "Annaliza", "Arnel", "Benedict", "Bernadette", "Carlo", "Carmela",
            "Christian", "Cristina", "Danilo", "Divina", "Edgar", "Elaine", "Emmanuel",
            "Erlinda", "Estrella", "Ferdinand", "Filomena", "Gemma", "Geraldine",
            "Hazel", "Ignacio", "Isabel", "Jaime", "Jasmine", "Joel", "Josefina",
            "Kristine", "Lalaine", "Leandro", "Lorna", "Marcelo", "Maricel", "Marilou",
            "Nelson", "Nina", "Pascual", "Perlita", "Ramon", "Raquel", "Rodel",
            "Rosalie", "Ruel", "Salvador", "Teresita", "Valentino", "Veronica", "Wilfredo");

    static final List<String> MIDDLE_NAMES = List.of(
            "Abad", "Aguilar", "Bautista", "Bonifacio", "Cabrera", "Cariño", "Dela Cruz",
            "Dimaculangan", "Escaner", "Gonzales", "Hernandez", "Jacinto", "Lacuesta",
            "Magbanua", "Navarro", "Ocampo", "Panganiban", "Quiamco", "Rosales",
            "Sison", "Tolentino", "Villamor");

    static final List<String> LAST_NAMES = List.of(
            "Abarca", "Alcantara", "Alonzo", "Ancheta", "Arevalo", "Bacani", "Balagtas",
            "Berbano", "Cabahug", "Caluya", "Camacho", "Canlas", "Cordial", "Dagohoy",
            "Dizon", "Elumba", "Espino", "Fajardo", "Flores", "Galang", "Guinto",
            "Ilagan", "Jabonillo", "Lagnason", "Lumbao", "Magtoto", "Mangubat",
            "Mationg", "Nabor", "Ocampo", "Olaguer", "Pabalan", "Pimentel",
            "Quimson", "Ramoso", "Salazar", "Sarmiento", "Tagalog", "Umali",
            "Valmores", "Villanueva", "Yumul", "Zabala");

    static final List<String> PROPOSAL_TOPICS = List.of(
            "Community-Based Mangrove Rehabilitation",
            "Seaweed Nursery Establishment",
            "Coastal Water Quality Monitoring",
            "Small-Scale Tilapia Hatchery",
            "Coral Reef Restoration Assessment",
            "Community Fish Landing Data System",
            "Milkfish Pond Productivity Study",
            "Mangrove Crab Fattening Enterprise",
            "Sustainable Aquaculture Feed Formulation",
            "Marine Protected Area Governance Review",
            "Barangay Solid Waste Reduction Program",
            "River Water Quality Profiling",
            "Urban Tree Canopy Assessment",
            "Indigenous Tree Species Propagation",
            "Household Rainwater Harvesting",
            "Coastal Erosion Vulnerability Mapping",
            "Agroforestry Demonstration Farm",
            "Environmental Education Module Development",
            "Science Laboratory Skills Enhancement",
            "Mother Tongue Reading Intervention",
            "Numeracy Remediation Program",
            "Local Heritage Documentation Project",
            "Student Research Mentoring Program",
            "Community Livelihood Skills Training",
            "Digital Literacy for Micro-Entrepreneurs",
            "Barangay Records Digitization",
            "Rural E-Commerce Readiness Study",
            "Local Tourism Data Dashboard",
            "Cooperative Financial Literacy",
            "Barangay Health Information Tracking",
            "Flood Early-Warning Mapping",
            "Climate-Resilient Crop Calendar",
            "Fisheries Value Chain Analysis",
            "Women's Cooperative Product Development",
            "Indigenous Food Processing",
            "School Feeding Program Assessment",
            "Youth Leadership Development",
            "Disaster Preparedness Curriculum",
            "Air Quality Sensor Network",
            "Seaweed Bioplastics Feasibility Study",
            "Community Seedbank Establishment",
            "Eco-Tourism Carrying Capacity Study",
            "Fisher Safety Equipment Program",
            "Municipal Fishers Registration System",
            "Cacao Nursery Village Enterprise",
            "Alternative Energy for Island Barangays",
            "Hazard-Resilient School Facilities Audit",
            "Community-Based Waste Recycling Hub");

    static final List<String> AGENDA_KEYS =
            List.of("dagat", "punla", "kalikasan", "negosyo", "tanglaw");

    record Site(String municipality, String province, String barangay) {
    }

    static final List<Site> SITES = List.of(
            new Site("Naawan", "Misamis Oriental", "Barangay Poblacion"),
            new Site("Initao", "Misamis Oriental", "Barangay Gimaylan"),
            new Site("Manticao", "Misamis Oriental", "Barangay Poblacion"),
            new Site("Libertad", "Misamis Oriental", "Barangay Dulong"),
            new Site("Tubod", "Lanao del Norte", "Barangay Baras"),
            new Site("Iligan City", "Lanao del Norte", "Barangay Suarez"),
            new Site("Ozamiz City", "Misamis Occidental", "Barangay Catadman"),
            new Site("Valencia City", "Bukidnon", "Barangay Poblacion"),
            new Site("Malaybalay City", "Bukidnon", "Barangay Casisang"),
            new Site("Maramag", "Bukidnon", "Barangay Anahawon"));

    static final List<String> QUALIFIERS = List.of(
            "Phase I", "Phase II", "Pilot Implementation", "Baseline Assessment",
            "Action Research", "Extension Program");

    static final List<String> DURATIONS = List.of(
            "6 months", "9 months", "12 months", "18 months", "24 months");

    static String college(int index) {
        return COLLEGES.get(Math.floorMod(index, COLLEGES.size()));
    }

    static String department(String college, int index) {
        List<String> departments = DEPARTMENTS.get(college);
        if (departments == null || departments.isEmpty()) {
            return "Research Office";
        }
        return departments.get(Math.floorMod(index, departments.size()));
    }

    static String specialization(String college, int index) {
        List<String> values = SPECIALIZATIONS.get(college);
        if (values == null || values.isEmpty()) {
            return "Interdisciplinary research";
        }
        return values.get(Math.floorMod(index, values.size()));
    }

    static String designation(int index) {
        return DESIGNATIONS.get(Math.floorMod(index, DESIGNATIONS.size()));
    }

    static String firstName(int index) {
        return FIRST_NAMES.get(Math.floorMod(index, FIRST_NAMES.size()));
    }

    static String middleName(int index) {
        return MIDDLE_NAMES.get(Math.floorMod(index, MIDDLE_NAMES.size()));
    }

    static String lastName(int index) {
        return LAST_NAMES.get(Math.floorMod(index, LAST_NAMES.size()));
    }

    /** Stable full name; the coprime index strides avoid repeats within seeded accounts. */
    static String personName(int index) {
        return firstName(index * 7)
                + " " + middleName(index * 5) + "."
                + " " + lastName(index * 11);
    }

    static Site site(int index) {
        return SITES.get(Math.floorMod(index, SITES.size()));
    }

    static String topic(int index) {
        return PROPOSAL_TOPICS.get(Math.floorMod(index, PROPOSAL_TOPICS.size()));
    }

    static String projectTitle(int proposalIndex) {
        String topic = topic(proposalIndex);
        Site site = site(proposalIndex / PROPOSAL_TOPICS.size() + proposalIndex);
        return topic + " in " + site.municipality() + ", " + site.province();
    }
}

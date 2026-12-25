package timesheet.model;

import java.util.Objects;

/** Ein Projekt, auf das Zeit gebucht werden kann. */
public class Project {

    private Integer id;
    private final String projectNumber;
    private final String projectName;
    private final String kundeName;
    private final String description;

    public Project(String projectNumber, String projectName, String kundeName, String description) {
        this(null, projectNumber, projectName, kundeName, description);
    }

    // Reihenfolge bewusst: Nummer vor Name (früher waren die beiden vertauscht)
    // kundeName darf hier leer sein: Projekte, die vor der neuen Spalte angelegt wurden, haben keinen Kunden.
    // Pflicht ist der Kunde nur beim Anlegen/Ändern über die API (siehe Dtos.ProjectDto.toModel).
    public Project(Integer id, String projectNumber, String projectName, String kundeName, String description) {
        this.id = id;
        this.projectNumber = Employee.requireText(projectNumber, "Projektnummer");
        this.projectName = Employee.requireText(projectName, "Projektname");
        this.kundeName = kundeName == null || kundeName.isBlank() ? null : kundeName.trim();
        this.description = description;
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public String getProjectNumber() { return projectNumber; }
    public String getProjectName() { return projectName; }
    public String getKundeName() { return kundeName; }
    public String getDescription() { return description; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Project)) return false;
        Project p = (Project) o;
        return Objects.equals(id, p.id) && projectNumber.equals(p.projectNumber)
                && projectName.equals(p.projectName) && Objects.equals(kundeName, p.kundeName)
                && Objects.equals(description, p.description);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, projectNumber, projectName, kundeName, description);
    }

    @Override
    public String toString() {
        return id + "\t" + projectNumber + "\t" + projectName + "\t" + (kundeName == null ? "" : kundeName)
                + "\t" + (description == null ? "" : description);
    }
}


package com.example.internship_ai_backend.dto;

import com.example.internship_ai_backend.entity.Student;
import java.time.LocalDateTime;

public class StudentResponse {

    private Integer id;
    private String name;
    private String email;
    private String username;
    private String authProvider;
    private String studentClass;
    private String skills;
    private String preferredDomain;
    private String qualification;
    private String secondaryEmail;
    private String contactNumber;
    private String college;
    private LocalDateTime createdAt;

    public StudentResponse(Student student) {
        this.id = student.getId();
        this.name = student.getName();
        this.email = student.getEmail();
        this.username = student.getUsername();
        this.authProvider = student.getAuthProvider();
        this.studentClass = student.getStudentClass();
        this.skills = student.getSkills();
        this.preferredDomain = student.getPreferredDomain();
        this.qualification = student.getQualification();
        this.secondaryEmail = student.getSecondaryEmail();
        this.contactNumber = student.getContactNumber();
        this.college = student.getCollege();
        this.createdAt = student.getCreatedAt();
    }

    public Integer getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getUsername() { return username; }
    public String getAuthProvider() { return authProvider; }
    public String getStudentClass() { return studentClass; }
    public String getSkills() { return skills; }
    public String getPreferredDomain() { return preferredDomain; }
    public String getQualification() { return qualification; }
    public String getSecondaryEmail() { return secondaryEmail; }
    public String getContactNumber() { return contactNumber; }
    public String getCollege() { return college; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}

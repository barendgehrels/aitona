package org.barend.aitona.tree

/** The GEDCOM 5.5.5 sample as the service gives it: Robert x Mary with Joe, and Robert alone with Joe adopted */
val sampleTree = TreeResponse(
    individuals = listOf(
        TreeIndividual(1, "Robert Eugene Williams", "Williams", "M",
            birth = TreeEvent("2 Oct 1822", "18221002e", "Weston"), death = TreeEvent("14 Apr 1905", "19050414e", "Stamford")),
        TreeIndividual(2, "Mary Ann Wilson", "Wilson", "F", birth = TreeEvent("BEF 1828", "18280000a", "Connecticut")),
        TreeIndividual(3, "Joe Williams", "Williams", "M", birth = TreeEvent("11 Jun 1861", "18610611e", "Idaho Falls")),
    ),
    families = listOf(
        TreeFamily(1, husband = 1, wife = 2, children = listOf(TreeChild(3))),
        TreeFamily(2, husband = 1, children = listOf(TreeChild(3, adopted = true))),
    ),
)
